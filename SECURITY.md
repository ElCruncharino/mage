# Security policy

## Reporting a vulnerability

Please don't open a public issue for a security problem. Report it privately through
GitHub's security advisories: https://github.com/ElCruncharino/mage/security/advisories/new

Include what you found, how to reproduce it, and the version or commit you tested.
We'll reply as soon as we can.

## What's in scope

- The Android app in this repository.
- The key page at https://elcruncharino.github.io/mage/mage-link/, built from `docs/mage-link/`.
  That page reads the public key from the URL fragment, which browsers don't send to the server.
