# Altitude Dragonfly drivers - 1.1.0 testing

This branch is the start of 1.1.0 development. It currently contains the 1.0.0 naming baseline with version identifiers and import URLs changed for this test branch. Six-speed mapping, report handling, reversal improvements, and capability diagnostics have not been implemented yet.

The 1.0.0 baseline is saved on main and dragonfly-1.0.0. Neither version is confirmed working until compiled and tested on Hubitat.

Install AltitudeDragonflyParent.groovy, AltitudeDragonflyFan.groovy, and AltitudeDragonflyLight.groovy. The parent creates the renamed fan and light child types. Existing devices may require manual driver selection; this change performs no migration or device deletion.

Source version: 1.1.0 (testing). Import URLs deliberately point to dragonfly-1.1.0-test. Lifecycle methods record driverVersion as device data.

Original code and attribution: Mavrrick / Hubitat Inc. See LICENSE and source headers.
