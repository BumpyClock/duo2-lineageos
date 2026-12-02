# Sources

This port builds a system image from upstream open source trees and local patches. Original upstream terms apply to each upstream source and fetched patch. Exact upstream notices are copied in [../LICENSES/](../LICENSES/).

## Source Origins

- **LineageOS patched trees** modify Android `frameworks/base`, `packages/apps/Launcher3`, `packages/apps/Settings`, and `packages/services/Telecomm` against LineageOS sources. Pinned revisions appear in [../panel-port/series.tsv](../panel-port/series.tsv). The exact source manifest is [../build-tools/manifest.xml](../build-tools/manifest.xml).
- **Framework patch** includes attributed Apache-2.0 work from upstream [Archfx/duo-de](https://github.com/Archfx/duo-de) at commit `0c5df2bd`.
- **Compatibility patches** are fetched by the build from [cawilliamson/treble_restlessos](https://github.com/cawilliamson/treble_restlessos) and [Archfx/duo-de](https://github.com/Archfx/duo-de) under original upstream terms.
- **Posture service** is locally implemented Java. [Archfx/duoPosture](https://github.com/Archfx/duoPosture/tree/d887801cded44a94145845bfa1565359d36daa1c) served as a reference for sensor IDs and API meaning.
- **HIDL definitions** use six definition files selected at prepare time from [Archfx/duoVendor](https://github.com/Archfx/duoVendor) at commit `f3bebbfd26ae5bc098239905d5d1153884bb4eed`. Their upstream provenance stays distinct from redistributing firmware.
- **Camera 94** comes separately from [GrapheneOS Camera releases](https://github.com/GrapheneOS/Camera/releases/tag/94) at tag `94`.

## Device Partitions

The system image reuses existing stock boot/kernel and vendor partitions on the device.
