# Altitude Dragonfly drivers

Version 1.0.0 is a naming-only baseline derived from Mavrrick's Altitude Matter drivers. It has not been validated on Hubitat and is not yet a confirmed working release. Existing Matter behavior, including the upstream seven-speed mapping, is retained.

Install all three driver sources: AltitudeDragonflyParent.groovy, AltitudeDragonflyFan.groovy, and AltitudeDragonflyLight.groovy. The parent creates children using the renamed fan and light definitions. Existing installed devices may need their driver types selected manually; no migration or device deletion is performed.

The driverVersion data value is recorded by lifecycle methods; getDriverVersion() returns the source version. Import URLs point to this fork.

Development continues on dragonfly-1.1.0-test. Future changes will address six-speed mapping, reported speeds, reversal, and capability diagnostics. Hubitat compilation and device testing are required before calling a version working.

Original code and attribution: Mavrrick / Hubitat Inc. See the repository LICENSE and source headers.
