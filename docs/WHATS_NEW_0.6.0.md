## 0.6.0 — new signing key

The release signing key was replaced. The previous key (certificate SHA-256
846d7863...b45e) had no recoverable copy of its keystore file, only a write-only CI
secret, so it could not be backed up. The new key was generated and backed up in
the same step, and CI now signs with it.

Android treats a different signing key as a different publisher, so 0.5.x
will not update over 0.6.0: uninstall Momo Subtitle once, then install 0.6.0.
Models and projects stored in the app are removed by the uninstall.
No code changed from 0.5.1.
