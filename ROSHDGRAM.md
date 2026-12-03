# RoshdGram

**RoshdGram** (`roshdgram`) is an Android messaging application project.

This repository contains GPL-licensed upstream-derived Android client code and RoshdGram-specific modifications. The product identity, access-code onboarding, owner controls, Premium workflow, and independent backend integration are tracked in [the Persian product specification](docs/ROSHDGRAM_PRODUCT_SPEC_FA.md).

## Current development branch

`roshdgram/2.0-code-auth`

## Important

- Target Android ABI: `arm64-v8a` only.
- Registration uses one-time access codes (60 characters for users, 70 characters for the owner); no phone-number or email sign-in.
- Never commit raw access codes, signing keys, service-role keys, or other secrets.
- The current upstream-derived client still contains Telegram/MTProto components. An independent RoshdGram backend requires replacing those components, not merely rebranding the application.
- GPL notices and source-distribution obligations must be preserved. See [LICENSE](LICENSE).

This branch is a work in progress. A successful CI build or a production-ready messaging service must not be inferred until the corresponding workflow and integration tests pass.
