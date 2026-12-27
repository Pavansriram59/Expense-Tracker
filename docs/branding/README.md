# TrueSpend Android branding

The selected **Smart Wallet** mark pairs a geometric wallet silhouette with a check cut out of the wallet body. It signifies a reviewed transaction. The Android launcher mark uses deep emerald (`#07392F`) and mint (`#A8F6D0`), solid fills, and no lettering.

- [1024 × 1024 scalable master](truespend-smart-wallet.svg)
- [Launcher shape and small-size preview](truespend-smart-wallet-preview.svg)
- [Earlier concept sheet](truespend-icon-concepts.svg) — superseded by Smart Wallet

The adaptive foreground uses a 108-unit viewport. All control points and visible geometry lie in `x=29…79, y=34…73`, inside a radius of 32.02 units about the center, leaving clearance within the 66-unit diameter safe circle. The background is an opaque solid layer. The Android 13+ monochrome layer uses the same cutout and lets the system provide themed colors.

The manifest uses regular and round launcher resources. Android 8+ receives adaptive resources; the unqualified vector fallbacks provide regular and round legacy silhouettes at any density. Neither adds dependencies. The launcher label remains TrueSpend and Android 12+ can use the new launcher icon for its default system splash; there is no custom splash screen.

When changing the mark, keep the path synchronized across the master, foreground, monochrome, and legacy vectors. The preview simulates masks and wallpaper colors; it does not represent captures from a running launcher.
