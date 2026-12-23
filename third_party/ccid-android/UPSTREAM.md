# Vendored USB CCID transport

- Upstream: https://github.com/omerbustun/ccid-android
- Reviewed and vendored revision: `e9c03c606ac9926065083dc99fa6f2c30bd08738`
- License: Apache-2.0; see the adjacent `LICENSE` and `NOTICE` files.
- The Gradle module path and version are adapted for the eSIM MiniLPA build. The CCID source files are kept verbatim.
- Upstream reports that several paths have not been exercised on physical hardware. This module is therefore an experimental USB transport, not a claim of supported reader/eUICC combinations or a complete LPA.

Check upstream for security fixes and protocol changes before updating the vendored revision. Keep hardware test results tied to an exact reader model, card model, and firmware.
