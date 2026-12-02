# LineageOS 24 for Surface Duo 2

This is an unofficial port of LineageOS 24 (Android 17) for the Microsoft Surface Duo 2. Version 0.1 is an experimental proof of concept. It may be highly unstable and isn't ready for use as your daily driver. If you try it, please use it at your own risk.

[![Duo 2 walkthrough showing the taskbar, Overview, and moving an app between screens](docs/media/navigation.webp)](docs/media/navigation.mp4)

[Watch the 46-second walkthrough (MP4)](docs/media/navigation.mp4)

The walkthrough shows the installed Android version, then opens Camera and Overview from each screen. It shows how to move an app across the hinge, both while it is running and from its Overview card.

## Dual-screen behavior

Each screen can run its own app. Pull up briefly to open the taskbar while both apps stay open. Swipe up on one screen to see its recent apps in a vertical stack. When an app spans both screens, page through Overview horizontally. Save two apps as an App Group to reopen each on its assigned screen.

## Source and build

The port uses the stock kernel and vendor firmware. Layouts account for the hinge, and the displays can switch from 90 Hz during interaction to 60 Hz at idle.

The repository contains the port as patches, overlays, and validation tools. The build guide explains how to compile the system image locally. Google packages, firmware dumps, and signing keys are excluded.

- [Build from source](docs/BUILD.md)
- [Launcher and platform patches](panel-port/)
- [Posture service and overlays](posture-port/)
- [Validation tools](tests/)
- [Source origins and notices](docs/SOURCES.md)

## Trademarks

All trademarks & logos etc belong to their respective owners. 

## Warranty

I provide this experimental port as is, without warranty. Installing or using it can erase your data or leave your device unusable. You assume that risk. To the extent permitted by law, I accept no liability for device damage, data loss, or other harm resulting from its use.
