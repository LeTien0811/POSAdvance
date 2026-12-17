# WP-MOBILE-UI-01 — Responsive layout stabilization
Date: 2026-12-18. Baseline: e7652f6d9ca3e528dc0f9277bf75caa101ebc245.
Owner device evidence: Android R2 Mock APK installed and opened; overflow reported at 39, 4.4, 10 and 9 pixels. R2 build and 39 tests passed **before** this patch, not evidence for this patch.

## Source changes
- Dashboard, POS and menu: replace fixed-aspect grids with lazy natural-height rows based on available width and system text scale.
- KPI and monetary values: preserve full source amount and symbol, allow thousands-group breaks on narrow cards; chart labels measured with text scaler, horizontal scrolling when needed, natural height.
- Orders, Inventory, Products: stack metadata and trailing value when width is insufficient; constrain wide rows. Product search and POS use scrollable slivers, including when keyboard reduces available height.
- POS: cart summary and checkout affordance sit immediately after search, before the scrollable product results; remain visible in the scroll content when search is empty. Same cart quantity/total logic, no payment implementation.
- Menu and app shell: natural-height module cards; adaptive navigation with scrollable labeled items when narrow/large text. Preserve Backend allowedFeatureIds and route mapping.
- Login retains scrollable form and browser callback; shared button, section header and empty/error state are adaptive. No global text scaling override, no API, Java, migration, deployment or auth changes.

## Verification
Responsive regression tests cover 8 viewport/text scale combinations, shell navigation, Dashboard chart, POS add and search/cart retention, Orders, Inventory, Menu, Products, Login and shared long-label/value controls. A narrow Products case simulates keyboard insets. Golden images remain unchanged pending execution and intentional visual review.
Flutter SDK/Dart not installed in implementation environment. flutter analyze/test/build: NOT_RUN. Android device retest: NOT_RUN. No production acceptance granted. Debt/Tasks real API-specific screens are not included in this test matrix.

## Owner verification
From a clean checkout of this Mobile commit:
```bash
cd posadvance-flutter/app
flutter pub get
flutter analyze
flutter test test/responsive_layout_test.dart
flutter test
flutter build apk --debug --dart-define=POSADVANCE_MOCK=true
adb install -r build/app/outputs/flutter-apk/app-debug.apk
```
Inspect all screens at device default and larger system font sizes, portrait/landscape, keyboard open/closed and light/dark. Scroll Dashboard chart and all module cards; verify cart totals and checkout placeholder. Capture any RenderFlex or golden differences; do not update goldens automatically to hide a regression. No integration merge/deploy until Owner review.

## Follow-up — Owner runtime evidence, 2026-12-18
At cafc0cd, Owner ran analyze with --no-fatal-infos (0 errors/warnings, 19 deprecated import infos). Responsive suite: 1 passed, 9 failed. All nine first failures reported setState callback returning a Future during POS or Products search. The search handler existed before the responsive change and was exposed by the new tests. Fix starts the request outside setState and assigns its Future in a synchronous block. The same source defect was also corrected in DebtScreen reload; added a widget regression for reload. Existing responsive tests are unchanged. Post-fix analyze/tests/build/device UAT: NOT_RUN, pending Owner execution. No change to mock data, API endpoints, payment, auth or integration branches.

## Follow-up — responsive retest at 1dd3ed7
Owner local evidence: analyze with --no-fatal-infos passed (20 deprecation infos, no errors/warnings); responsive suite 7/10 passed. Three cases (320x568/1.0, 360x640/1.0, 640x360/1.5) reached Menu after successful POS search, then attempted to tap the cached Products label above the visible viewport (AppBar hit). The subsequent search for a product failed because navigation had not occurred. Test-only change: bounded reverse scrolling, explicit hit-testability and ProductsScreen route assertion. No production layout, permissions or API changes. Post-fix tests/build/UAT NOT_RUN; no failures suppressed.
