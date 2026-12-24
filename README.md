# DukaSmart TZ

DukaSmart TZ is an offline-first Android app foundation for managing a small Tanzanian shop. It uses Tanzanian shillings (TZS), a dark interface with gold accents, and stores business records locally on the device.

## Included in this source version

- Dashboard: today's recorded sales, expenses, estimated cash difference, product count and low-stock count.
- Inventory: add products with SKU, category, opening quantity, buying price and selling price; view stock and record a one-item sale from inventory.
- Sales: quick one-item checkout, automatic stock reduction and recent sales history.
- Customers: save customer names and phone numbers, record outstanding debt and record repayments.
- Expenses: record expenses and review recent entries.
- Local persistence: Room database backed by SQLite; no account or internet connection is required for core records.

## Technology

- Kotlin
- Jetpack Compose + Material 3
- Room / SQLite
- Android Gradle Plugin 8.7.3
- Kotlin 2.0.21
- Minimum Android version: Android 8.0 (API 26)
- Target SDK: 35

## Build a debug APK

A GitHub Actions workflow is included at `.github/workflows/android-build.yml`. It attempts to build `app-debug.apk` on pushes to `main` and uploads the APK as an Actions artifact when the build succeeds.

To build locally, open the repository in a recent Android Studio installation, use JDK 17, allow Gradle to sync, and run the `app` configuration on an Android device or emulator.

## Important status

This is the initial functional source implementation, not a verified production release. The project has not yet been compiled or tested on a physical Android phone in this session. Before relying on it for real business records, verify the build and test sales, stock changes, debt repayments, and data retention.

Not yet included: barcode scanning, supplier/purchase orders, multi-item cart, printable receipts, refunds, advanced date-range reports, PDF/CSV export, and backup/restore. These should be added and tested before calling the product feature-complete.
