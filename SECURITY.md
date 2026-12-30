# Security

Report issues privately to the maintainer before public disclosure.

This app deliberately avoids high-risk Android privileges: no VPN, no
accessibility service, no device admin, no overlay permission, no CA certificate,
no TLS interception. The JavaScript bridge is limited to content-blocking data
and Popup Blocker storage; it cannot read files, cookies, credentials or native
settings.

The release APK is signed with a local RSA-4096 key. Verify the checksum and
signature in `VERIFICATION.md` before installing.
