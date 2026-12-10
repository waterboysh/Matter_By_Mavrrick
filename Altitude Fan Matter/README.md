# Altitude Dragonfly drivers - 1.0.3 testing

This branch is the start of 1.1.0 development. It currently contains the 1.0.0 naming baseline with version identifiers and import URLs changed for this test branch. Six-speed mapping, report handling, reversal improvements, and capability diagnostics are being added in this revision; six-speed mapping, report handling, and reversal improvements remain pending.

The 1.0.0 baseline is saved on main. Neither version is confirmed working until compiled and tested on Hubitat.

Install AltitudeDragonflyParent.groovy, AltitudeDragonflyFan.groovy, and AltitudeDragonflyLight.groovy. The parent creates the renamed fan and light child types. Existing devices may require manual driver selection; this change performs no migration or device deletion.

Source version: 1.0.3 (testing toward 1.1.0). Import URLs deliberately point to dragonfly-1.1.0-test. Lifecycle methods record driverVersion as device data.

Original code and attribution: Mavrrick / Hubitat Inc. See LICENSE and source headers.

## Development policy

All development stays on dragonfly-1.1.0-test until Scott requests otherwise. Test revisions use 1.0.X (starting at 1.0.1); reserve 1.1.0 for the final version. Do not update or merge into main without his instruction. Keep all three drivers on the same revision and keep import URLs pointing to their matching files on this test branch.

To update an already installed driver in Hubitat, use Import and then Save for each source. The first switch from an upstream or main-branch driver requires pasting the corresponding test-branch raw URL into Import; subsequent imports can use the source's import URL. GitHub commits do not automatically install code on the hub.

## 1.0.2 Matter capability query

On the parent device, run Query Matter Capabilities once. Wait 35 seconds and collect the Matter query info/warn log lines. Debug logging is not required. Log Matter Capabilities reprints the most recent saved results without contacting the fan.

Reads Descriptor DeviceTypeList, ServerList, ClientList and PartsList on endpoints 00, 01 and 02. Reads FanControl 0202 attributes 0000-000B and global GeneratedCommandList FFF8, AcceptedCommandList FFF9, AttributeList FFFB, FeatureMap FFFC and ClusterRevision FFFD on endpoint 02. FeatureMap bits 0-5 are decoded, including AirflowDirection bit 5; direction readback 0 means Forward and 1 means Reverse. Lists remain in Hubitat's parsed representation. No writes, invokes, subscription changes or polling are added. Queries do not automatically inspect endpoints beyond 00/01/02; root PartsList can reveal them for later investigation.

Responses matching diagnostic paths are captured instead of forwarded to existing event handlers during the 35-second window. This also captures subscription reports on the same paths, so displayed states may temporarily lag; normal processing resumes afterward. Missing or unsupported reads are reported without asserting feature absence. Error reports without a parsed endpoint/cluster/attribute path may appear only as unanswered paths.

Validation: source review of read-only paths, parse interception and timeout handling; no local Groovy/Hubitat runtime is available. Compilation and real-device response formats remain unverified.

References: https://community.hubitat.com/t/matter-driver-object/132162 and https://csa-iot.org/wp-content/uploads/2023/10/Matter-1.2-Application-Cluster-Specification.pdf (Fan Control cluster).

## 1.0.3 DeviceTypeList parser compatibility

Hub test of 1.0.2 compiled and returned FanControl revision 4, FeatureMap hex 20 (AirflowDirection), AttributeList [FFF8, FFF9, FFFB, FFFC, FFFD, 00, 01, 02, 03, 0B], PercentSetting/PercentCurrent hex 10 (16 percent), and AirflowDirection 00 (Forward). Root PartsList returned endpoints 01 and 02. Actual reversal writes remain untested.

Hubitat parseDescriptionAsMap threw ArrayIndexOutOfBoundsException for root and fan DeviceTypeList structured TLVs. Version 1.0.3 intercepts only read-attribute Descriptor DeviceTypeList messages before that parser and saves their original TLV with an explicit raw encoding label. It does not attempt to decode those structures. Other attributes retain normal parsing. This avoids the known exception shape; 1.0.3 still needs Hubitat compilation and query verification.

Validation: routing pattern checked against all three supplied DeviceTypeList examples and against FanMode and Descriptor ServerList nonmatches; interception order checked before the platform parser. These are static checks, not execution of Groovy on Hubitat.
