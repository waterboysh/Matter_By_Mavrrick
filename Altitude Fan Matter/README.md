# Altitude Dragonfly drivers - 1.0.4 testing

Development stays on `dragonfly-1.1.0-test` until Scott requests otherwise. Test revisions use 1.0.X; reserve 1.1.0 for the final version. Do not merge into or update main without his instruction. Main retains the 1.0.0 naming baseline. Git history preserves earlier revisions.

## Install and update

Import and Save all three sources: AltitudeDragonflyParent.groovy, AltitudeDragonflyFan.groovy, and AltitudeDragonflyLight.groovy. Their import URLs point to this test branch in waterboysh/Matter_By_Mavrrick. All three source versions are 1.0.4; only the parent has functional changes in this revision. Lifecycle methods record driverVersion in device data. Existing installed devices may require selecting their renamed driver types manually. No migration or device deletion is performed.

The names are Altitude Dragonfly - Parent Driver, Altitude Dragonfly Fan, and Altitude Dragonfly Light. Original Mavrrick and Hubitat Inc. attribution is retained; see LICENSE and source headers.

## Parent diagnostic commands

| Command | Reads | Completion |
| --- | --- | --- |
| Query Matter Capabilities | Full descriptors, fan and light capabilities and current settings | Within 35 seconds |
| Query Fan Status | Endpoint 02: FanMode, PercentSetting, PercentCurrent, AirflowDirection | Within 8 seconds |
| Query Light Status | Endpoint 01: OnOff, CurrentLevel, ColorTemperatureMireds, ColorMode | Within 8 seconds |
| Log Matter Capabilities | Reprints saved results from whichever query ran most recently | Immediate; no device request |

Queries log at info/warn without enabling debug logging. Quick queries finish early if all four paths reply. For remote testing, remain on the parent device page and wait 10 seconds after a quick query before changing the next setting. Wait 40 seconds after the full scan. A query cannot start while another is active.

All queries read only. They do not write settings, invoke device commands, change subscriptions, or add polling. Each query replaces the previous saved diagnostic results. Responses matching queried paths are captured rather than passed to existing event handlers during its query window, including subscription reports on those paths; displayed states may temporarily lag. Configure cancels the summary timer, so avoid it during a query. A timeout/missing reply does not prove an attribute is unsupported.

### Full scan coverage

Descriptor cluster 001D on endpoints 00/01/02: DeviceTypeList, ServerList, ClientList and PartsList. Root PartsList reveals other endpoints but does not automatically scan them.

FanControl 0202 on endpoint 02: attributes 0000-000B plus GeneratedCommandList FFF8, AcceptedCommandList FFF9, AttributeList FFFB, FeatureMap FFFC and ClusterRevision FFFD.

Light on endpoint 01:
- OnOff 0006: OnOff 0000.
- LevelControl 0008: CurrentLevel 0000, MinLevel 0002, MaxLevel 0003.
- ColorControl 0300: ColorTemperatureMireds 0007, ColorMode 0008, ColorCapabilities 400A, ColorTempPhysicalMinMireds 400B, ColorTempPhysicalMaxMireds 400C.
- All three light clusters also read the five global attributes listed above.

Full scan: 53 paths total, individually paced at 300 ms. Optional attributes may not reply.

### Interpreting results

Raw parsed values remain in saved results and log lines. Additional friendly logs show fan percentages, light on/off, brightness on the Matter 0-254 scale as an approximate percentage, and mired color temperatures as approximate Kelvin. Power and level are separate: a retained brightness does not imply the light is on. Minimum mireds corresponds to the coolest supported Kelvin; maximum mireds to the warmest. Invalid/null values are not converted. ColorControl FeatureMap and ColorCapabilities bits 0-4 are decoded; FanControl features include AirflowDirection bit 5. Advertised features do not establish that a write or physical action succeeds.

DeviceTypeList structures are intercepted before Hubitat's parser and saved as raw TLV, avoiding the exception observed on 1.0.2. Other complex values retain Hubitat's parsed representation.

## Device testing and pending work

Version 1.0.3 compiled and completed a query on the hub without the DeviceTypeList exceptions. FanControl revision 4, FeatureMap hex 20, AttributeList [FFF8, FFF9, FFFB, FFFC, FFFD, 00, 01, 02, 03, 0B]. Forward readback is 00; reversal writes are still untested.

Remote speed tests support Off=0 and speeds 1-6=16,32,48,64,80,100 percent. Speed 1 was confirmed in earlier queries; the later batch captured Off and speeds 2-6. Reports arrived outside query windows. Some changes also occurred during active queries and duplicate query starts were rejected. Operational seven-speed mapping remains unchanged and still needs correction.

1.0.4 validation: source review confirmed operational parse handlers remain unchanged; 24 added light paths are unique; paced requests fit query windows; quick queries each read four attributes; percentage/Kelvin arithmetic examples checked. No Groovy/Hubitat runtime is available locally. Hubitat compilation, light response formats, limits and quick-query completion still require testing.

## References

- https://community.hubitat.com/t/matter-driver-object/132162
- https://csa-iot.org/wp-content/uploads/2023/10/Matter-1.2-Application-Cluster-Specification.pdf
- https://github.com/project-chip/connectedhomeip/blob/master/data_model/1.4/clusters/ColorControl.xml
- https://github.com/project-chip/connectedhomeip/blob/master/data_model/1.4/clusters/LevelControl.xml
