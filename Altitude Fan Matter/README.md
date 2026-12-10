# Altitude Dragonfly drivers - 1.0.1 testing

This branch is the start of 1.1.0 development. It currently contains the 1.0.0 naming baseline with version identifiers and import URLs changed for this test branch. Six-speed mapping, report handling, reversal improvements, and capability diagnostics have not been implemented yet.

The 1.0.0 baseline is saved on main. Neither version is confirmed working until compiled and tested on Hubitat.

Install AltitudeDragonflyParent.groovy, AltitudeDragonflyFan.groovy, and AltitudeDragonflyLight.groovy. The parent creates the renamed fan and light child types. Existing devices may require manual driver selection; this change performs no migration or device deletion.

Source version: 1.0.1 (testing toward 1.1.0). Import URLs deliberately point to dragonfly-1.1.0-test. Lifecycle methods record driverVersion as device data.

Original code and attribution: Mavrrick / Hubitat Inc. See LICENSE and source headers.

## Development policy

All development stays on dragonfly-1.1.0-test until Scott requests otherwise. Test revisions use 1.0.X (starting at 1.0.1); reserve 1.1.0 for the final version. Do not update or merge into main without his instruction. Keep all three drivers on the same revision and keep import URLs pointing to their matching files on this test branch.

To update an already installed driver in Hubitat, use Import and then Save for each source. The first switch from an upstream or main-branch driver requires pasting the corresponding test-branch raw URL into Import; subsequent imports can use the source's import URL. GitHub commits do not automatically install code on the hub.
