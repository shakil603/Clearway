package app.clearway.shield.vpn;

import android.app.Notification;
import android.content.Context;
import android.content.Intent;
import android.net.VpnService;
import android.os.Build;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import android.content.pm.ServiceInfo;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import app.clearway.shield.R;
import app.clearway.shield.browser.Notifier;
import app.clearway.shield.core.DnsBlocklist;
import app.clearway.shield.core.DnsCodec;
import app.clearway.shield.data.Prefs;

/**
 * AdGuard-style DNS blocking: the tunnel is handed the device's resolver address and answers
 * queries for domains on the shipped blocklist with NXDOMAIN; everything else is forwarded to the
 * resolver the user chose.
 *
 * <p>Deliberately the <em>smallest</em> possible tunnel. The only route that goes into it is the
 * virtual resolver's own /32 — there is no default route, no route for the network's real resolvers,
 * and no blocking mode. Anything else (a browser doing its own DNS-over-TLS, an app querying
 * 1.1.1.1 directly) keeps using the physical interface exactly as it did before this service existed.
 * An earlier build routed the real resolvers into the tunnel while only understanding plain UDP/53,
 * which hung Chrome's secure DNS and is the reason those routes are gone.
 *
 * <p>Consequence, stated plainly: a client that bypasses the system resolver (Chrome's built-in DNS
 * client, any DNS-over-TLS/HTTPS server) is <em>not</em> filtered by this mode. It still works, which
 * matters more. The in-browser filter in this app covers browsing.
 *
 * <p>Reading is never blocked on the network: forwarding runs on a small pool so a slow or unreachable
 * upstream cannot stall every other query in the device.
 */
public final class DnsVpnService extends VpnService {
    public static final String ACTION_START = "app.clearway.shield.action.DNS_START";
    public static final String ACTION_STOP = "app.clearway.shield.action.DNS_STOP";
    private static final int NOTIFICATION = 9100;
    private static final String LIST = "rules/dns-block.txt";

    /** Read by the settings page, so the user can see the mode is actually doing something. */
    public static final AtomicLong QUERIES = new AtomicLong();
    public static final AtomicLong BLOCKED = new AtomicLong();
    public static final AtomicLong IGNORED = new AtomicLong();
    public static volatile String lastBlocked = "";
    private static volatile boolean running;
    private static volatile int domainsLoaded;

    private Thread worker;
    private volatile ParcelFileDescriptor tunnel;
    private volatile String upstream = DnsPolicy.DEFAULT_UPSTREAM;
    private final DnsBlocklist list = new DnsBlocklist();
    /** Set while the tunnel is up, so the settings screen can change exceptions in place. */
    private static volatile DnsBlocklist live;
    /** In-flight forwards. Also the admission control: past {@link DnsPolicy#MAX_RELAYS} we drop. */
    private final AtomicInteger relays = new AtomicInteger();
    private ThreadPoolExecutor pool;
    private volatile long lastNotifyAt;

    public static boolean isRunning() { return running; }

    public static int domainsLoaded() { return domainsLoaded; }

    /**
     * Push a new exception list into the running tunnel. Without this the "Never blocked" edits in
     * settings would only take effect the next time the VPN is started, which reads as a dead
     * control. No-op when the tunnel is not running.
     */
    public static void applyAllowlist(java.util.List<String> domains) {
        DnsBlocklist b = live;
        if (b != null) b.allow(domains);
    }

    /** The list the tunnel is using right now, for the settings screen's own counters. */
    public static DnsBlocklist liveList() { return live; }

    public static void start(Context c) {
        Intent i = new Intent(c, DnsVpnService.class).setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) c.startForegroundService(i);
        else c.startService(i);
    }

    public static void stop(Context c) {
        c.startService(new Intent(c, DnsVpnService.class).setAction(ACTION_STOP));
    }

    @Override public void onCreate() {
        super.onCreate();
        Notifier.create(this);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            // Switch the user's choice off as well, otherwise the guarded restart in MainActivity
            // would bring the tunnel straight back the next time the app is opened, and the user
            // would read that as the Stop button not working.
            try { new Prefs(this).setDnsBlockingEnabled(false); } catch (Exception ignored) {}
            shutdown();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (running) return START_STICKY;
        worker = new Thread(this::run, "clearway-dns");
        worker.start();
        return START_STICKY;
    }

    private void run() {
        try {
            try (java.io.InputStream in = getAssets().open(LIST)) {
                list.load(in);
            } catch (Exception e) {
                domainsLoaded = 0;
            }
            list.allow(new Prefs(this).allowlist());
            domainsLoaded = list.size();
            if (domainsLoaded == 0) {
                // Nothing to filter with (missing or empty asset). Starting anyway would hand the
                // user a VPN key that appears to work while blocking nothing, so refuse instead.
                running = false;
                stopSelf();
                return;
            }
            live = list;
            upstream = DnsPolicy.normalizeUpstream(new Prefs(this).dnsUpstream());
            ParcelFileDescriptor pfd = openTunnel();
            if (pfd == null) { shutdown(); stopSelf(); return; }
            tunnel = pfd;
            pool = newPool();
            running = true;
            notifyForeground(domainsLoaded + " domains loaded", true);
            loop(pfd);
        } catch (Exception e) {
            // A broken tunnel must never leave the device without DNS: close it and bow out.
            // The system resolver goes back to the physical network the moment the interface dies.
        } finally {
            shutdown();
            stopSelf();
        }
    }

    /**
     * DNS only, and only for clients that use the system resolver: the tunnel owns the virtual
     * resolver address and nothing else. No {@code addRoute("0.0.0.0", 0)}, no {@code setBlocking} —
     * either one turns this into a black hole for the rest of the phone.
     */
    private ParcelFileDescriptor openTunnel() {
        try {
            Builder b = new Builder()
                    .setSession("Clearway DNS blocking")
                    .addAddress(DnsPolicy.TUNNEL_ADDRESS, DnsPolicy.TUNNEL_PREFIX)
                    .addDnsServer(DnsPolicy.TUNNEL_DNS)
                    .addRoute(DnsPolicy.TUNNEL_DNS, 32);
            return b.establish();
        } catch (Exception e) {
            return null;
        }
    }

    private ThreadPoolExecutor newPool() {
        ThreadFactory tf = r -> {
            Thread t = new Thread(r, "clearway-dns-relay");
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        };
        ThreadPoolExecutor p = new ThreadPoolExecutor(2, 8, 30, TimeUnit.SECONDS,
                new LinkedBlockingQueue<Runnable>(DnsPolicy.MAX_RELAYS), tf);
        p.allowCoreThreadTimeOut(true);
        return p;
    }

    private void loop(ParcelFileDescriptor pfd) throws Exception {
        FileInputStream in = new FileInputStream(pfd.getFileDescriptor());
        final FileOutputStream out = new FileOutputStream(pfd.getFileDescriptor());
        byte[] buf = new byte[2048];
        while (!Thread.currentThread().isInterrupted()) {
            int n = in.read(buf);
            if (n <= 0) continue;
            // Only UDP on port 53 is answered: a TCP retry (which this tunnel cannot serve), a
            // fragment, or anything else is dropped rather than guessed at. Nothing is routed here
            // that is not addressed to the virtual resolver, so nothing legitimate is lost.
            if (!DnsCodec.isUdpPort(buf, n, DnsPolicy.UPSTREAM_PORT)) {
                IGNORED.incrementAndGet();
                continue;
            }
            byte[] dns = DnsCodec.dnsPayload(buf, n);
            if (dns == null || !DnsCodec.isQuery(dns, dns.length)) {
                IGNORED.incrementAndGet();
                continue;
            }
            QUERIES.incrementAndGet();
            byte[] answer = DnsPolicy.answerFor(list, dns, dns.length);
            if (answer != null) {
                BLOCKED.incrementAndGet();
                String name = DnsCodec.queryName(dns, dns.length);
                if (name != null) lastBlocked = name;
                writeReply(buf, n, answer, out);
                updateStatus();
                continue;
            }
            final byte[] packet = new byte[n];
            System.arraycopy(buf, 0, packet, 0, n);
            final byte[] query = DnsPolicy.forwardPayload(buf, n);
            if (query == null) { IGNORED.incrementAndGet(); continue; }
            if (relays.incrementAndGet() > DnsPolicy.MAX_RELAYS) {
                relays.decrementAndGet();
                IGNORED.incrementAndGet();     // saturated: dropping one lookup beats stalling them all
                continue;
            }
            final ThreadPoolExecutor p = pool;
            if (p == null) { relays.decrementAndGet(); continue; }
            try {
                p.execute(() -> {
                    try {
                        relay(query, packet, out);
                    } finally {
                        relays.decrementAndGet();
                    }
                });
            } catch (Exception e) {
                relays.decrementAndGet();
                IGNORED.incrementAndGet();
            }
            updateStatus();
        }
    }

    /** An unblocked query goes to the chosen resolver as a plain DNS message, answer written back. */
    private void relay(byte[] dnsQuery, byte[] requestPacket, FileOutputStream out) {
        DatagramSocket sock = null;
        try {
            sock = new DatagramSocket();
            if (!protect(sock)) return;                 // bypass our own tunnel, no recursion
            sock.setSoTimeout(DnsPolicy.RELAY_TIMEOUT_MS);
            InetAddress dest = InetAddress.getByName(upstream);
            sock.send(new DatagramPacket(dnsQuery, dnsQuery.length, dest, DnsPolicy.UPSTREAM_PORT));
            byte[] reply = new byte[2048];
            DatagramPacket p = new DatagramPacket(reply, reply.length);
            sock.receive(p);
            int len = p.getLength();
            if (len < 12 || len > DnsPolicy.RELAY_MAX_REPLY) return;   // cannot fit the tunnel
            byte[] payload = new byte[len];
            System.arraycopy(p.getData(), p.getOffset(), payload, 0, len);
            // The socket hands back the bare DNS message (the kernel took the IPv4/UDP headers off),
            // which is exactly what encapsulateReply expects.
            writeReply(requestPacket, requestPacket.length, payload, out);
        } catch (Exception e) {
            // A failed lookup is the app's problem to retry, not a reason to stop the service.
        } finally {
            if (sock != null) sock.close();
        }
    }

    private void writeReply(byte[] request, int len, byte[] dnsReply, FileOutputStream out) {
        try {
            byte[] pkt = DnsCodec.encapsulateReply(request, len, dnsReply);
            if (pkt == null) return;
            synchronized (out) { out.write(pkt); out.flush(); }
        } catch (Exception ignored) {
            // The page closed its socket mid-query; nothing to do.
        }
    }

    private void updateStatus() {
        notifyForeground(BLOCKED.get() + " of " + QUERIES.get() + " lookups blocked", false);
    }

    /** Notification updates are throttled: a browser can query hundreds of names a minute. */
    private void notifyForeground(String text, boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastNotifyAt < DnsPolicy.NOTIFY_INTERVAL_MS) return;
        lastNotifyAt = now;
        try {
            Notification n = new Notification.Builder(this, Notifier.SERVICES)
                    .setContentTitle("Clearway DNS blocking")
                    .setContentText(text)
                    .setSmallIcon(R.drawable.ic_shield)
                    .setOngoing(true)
                    // A stop control, because "turn it off" must be reachable from wherever the
                    // status is shown — not only by hunting for the screen that started it.
                    .addAction(new Notification.Action.Builder(R.drawable.ic_close, "Turn off", stopIntent()).build())
                    .build();
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIFICATION, n);
            }
        } catch (Exception ignored) {
            // The user may have switched notifications off; the filter keeps working either way.
        }
    }

    private android.app.PendingIntent stopIntent() {
        android.content.Intent i = new android.content.Intent(this, DnsVpnService.class)
                .setAction(ACTION_STOP);
        return android.app.PendingIntent.getService(this, 9100, i,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
    }

    private void shutdown() {
        running = false;
        live = null;                       // settings edits must not reach a stopped tunnel
        ThreadPoolExecutor p = pool;
        pool = null;
        if (p != null) p.shutdownNow();
        Thread w = worker;
        worker = null;
        if (w != null) w.interrupt();
        ParcelFileDescriptor fd = tunnel;
        tunnel = null;
        if (fd != null) { try { fd.close(); } catch (Exception ignored) {} }
        try { stopForeground(STOP_FOREGROUND_REMOVE); } catch (Exception ignored) {}
    }

    @Override public void onDestroy() {
        shutdown();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
