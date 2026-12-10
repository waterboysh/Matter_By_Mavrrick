/*
	Altitude Dragonfly - Parent Driver

	Copyright 2023 Hubitat Inc.  All Rights Reserved

	2024-10-25 0.0.1 mavrrick
		-initial pub
    
    Adapted for the Altitude Dragonfly Matter fan

    Dragonfly version 1.0.4: read-only Matter capability query; Hubitat validation pending.
    Based on Mavrrick's Altitude Matter drivers; original attribution retained.
*/

import groovy.transform.Field

@Field static final String  IMPORT_URL =  'https://raw.githubusercontent.com/waterboysh/Matter_By_Mavrrick/dragonfly-1.1.0-test/Altitude%20Fan%20Matter/AltitudeDragonflyParent.groovy'

@Field static final String DRIVER_VERSION = '1.0.4'

String getDriverVersion() { return DRIVER_VERSION }


@Field static final String   DEVICE_TYPE = 'MATTER_FAN'
@Field static final String   FAN_ENDPOINT = '02'
@Field static final String   CT_ENDPOINT = '01'
// @Field static final String   TEMP_ENDPOINT= '04'
// @Field static final String   OCCUPANCY_ENDPOINT= '06'

import groovy.transform.Field

metadata {
    definition (name: "Altitude Dragonfly - Parent Driver", namespace: "Mavrrick", author: "Mavrrick", importUrl: IMPORT_URL) {
        capability "Configuration"
        capability "Initialize"
        command "queryMatterCapabilities"
        command "logMatterCapabilities"
        command "queryFanStatus"
        command "queryLightStatus"
        capability "Refresh"        
        
        fingerprint endpointId:"01", inClusters:"001D,0003,0004,0062,0006,0008,0300", outClusters:"", model:"SmartCeilingFan", manufacturer:"Eran", controllerType:"MAT"

    }
    preferences {
        input(name:"logEnable", type:"bool", title:"Enable debug logging", defaultValue:false)
        input(name:"txtEnable", type:"bool", title:"Enable descriptionText logging", defaultValue:true)
    }
}


/*
 * On-demand read-only diagnostics. Values are kept in their Hubitat-parsed
 * representation. In particular, complex Descriptor lists are not TLV-decoded.
 * Sources: Hubitat Matter Driver Object documentation; CSA Fan Control cluster.
 */
@Field static final Map DIAGNOSTIC_FAN_ATTRIBUTES = [
    0x0000: "FanMode", 0x0001: "FanModeSequence",
    0x0002: "PercentSetting", 0x0003: "PercentCurrent",
    0x0004: "SpeedMax", 0x0005: "SpeedSetting", 0x0006: "SpeedCurrent",
    0x0007: "RockSupport", 0x0008: "RockSetting",
    0x0009: "WindSupport", 0x000A: "WindSetting", 0x000B: "AirflowDirection",
    0xFFF8: "GeneratedCommandList", 0xFFF9: "AcceptedCommandList",
    0xFFFB: "AttributeList", 0xFFFC: "FeatureMap", 0xFFFD: "ClusterRevision"
]


@Field static final Map DIAGNOSTIC_LIGHT_ATTRIBUTES = [
    0x0006: [0x0000: "OnOff"],
    0x0008: [0x0000: "CurrentLevel", 0x0002: "MinLevel", 0x0003: "MaxLevel"],
    0x0300: [0x0007: "ColorTemperatureMireds", 0x0008: "ColorMode",
             0x400A: "ColorCapabilities", 0x400B: "ColorTempPhysicalMinMireds",
             0x400C: "ColorTempPhysicalMaxMireds"]
]

void queryFanStatus() { queryQuickStatus(false) }
void queryLightStatus() { queryQuickStatus(true) }

private void queryQuickStatus(Boolean light) {
    if ((state.matterQueryUntil ?: 0L) > now()) {
        log.warn "Matter query already running; wait for its summary."
        return
    }
    Map pending = [:]
    List<String> requests = []
    Map clusters = light ?
        [0x0006: [0x0000: "OnOff"], 0x0008: [0x0000: "CurrentLevel"],
         0x0300: [0x0007: "ColorTemperatureMireds", 0x0008: "ColorMode"]] :
        [0x0202: [0x0000: "FanMode", 0x0002: "PercentSetting",
                  0x0003: "PercentCurrent", 0x000B: "AirflowDirection"]]
    Integer ep = light ? 0x01 : 0x02
    clusters.each { Integer cluster, Map attrs ->
        attrs.each { Integer attr, String label ->
            pending[diagnosticPath(ep, cluster, attr)] = (light ? "Light." : "FanControl.") + label
            requests.add(matter.readAttributes([matter.attributePath(ep, cluster, attr)]))
        }
    }
    startMatterDiagnostic(pending, requests, 8, light ? "light status" : "fan status")
}

private void startMatterDiagnostic(Map pending, List<String> requests, Integer seconds, String scope) {
    unschedule("finishMatterQuery")
    state.matterQueryResults = [:]
    state.matterQueryPending = pending
    state.matterQueryScope = scope
    state.matterQueryUntil = now() + seconds * 1000L
    log.info "Matter query v" + DRIVER_VERSION + ": " + scope + "; " +
        pending.size() + " read-only paths; summary within " + seconds + " seconds."
    runIn(seconds, "finishMatterQuery")
    sendToDevice(requests, 300)
}

private void logDiagnosticReading(Long ep, Long cluster, Long attr, Object raw) {
    Long value = diagnosticUnsigned(raw)
    if (ep == 0x02L && cluster == 0x0202L && attr in [0x0002L, 0x0003L]) {
        if (value != null && value >= 0L && value <= 100L)
            log.info "Matter fan " + (attr == 0x0002L ? "setting" : "current") + ": " + value + "%"
        return
    }
    if (ep != 0x01L) return
    if (cluster == 0x0006L && attr == 0x0000L) {
        log.info "Matter light power: " + (raw == true || value == 1L ? "On" :
            raw == false || value == 0L ? "Off" : "unknown/null")
    } else if (cluster == 0x0008L && attr in [0x0000L, 0x0002L, 0x0003L]) {
        if (value != null && value >= 0L && value <= 254L) {
            log.info "Matter light level attribute " + diagnosticPath(1, 8, attr.intValue()) +
                ": raw=" + value + "/254, approximately " + Math.round(value * 100.0 / 254.0) +
                "% (power is reported separately)"
        }
    } else if (cluster == 0x0300L && attr in [0x0007L, 0x400BL, 0x400CL]) {
        if (value != null && value > 0L && value <= 0xFEFFL) {
            String meaning = attr == 0x400BL ? "coolest supported" :
                attr == 0x400CL ? "warmest supported" : "current"
            log.info "Matter light color temperature " + meaning + ": " + value +
                " mireds, approximately " + Math.round(1000000.0 / value) + " K"
        } else {
            log.info "Matter light color temperature: unknown/null or invalid; raw=" + raw
        }
    } else if (cluster == 0x0300L && attr in [0xFFFCL, 0x400AL]) {
        if (value != null) {
            List names = []
            [0: "HueSaturation", 1: "EnhancedHue", 2: "ColorLoop",
             3: "XY", 4: "ColorTemperature"].each { Integer bit, String name ->
                if ((value & (1L << bit)) != 0L) names.add(name)
            }
            log.info "Matter light " + (attr == 0xFFFCL ? "ColorControl features" : "ColorCapabilities") + ": " + names
        }
    }
}


void queryMatterCapabilities() {
    if ((state.matterQueryUntil ?: 0L) > now()) {
        log.warn "Matter query already running; wait for its summary."
        return
    }
    unschedule("finishMatterQuery")
    Map pending = [:]
    List<String> requests = []
    // Root PartsList reveals endpoints beyond this driver's known 01 and 02.
    // Inspect the Descriptor on root, light, and fan without changing driver state.
    [0x00, 0x01, 0x02].each { Integer ep ->
        [0x0000: "DeviceTypeList", 0x0001: "ServerList",
         0x0002: "ClientList", 0x0003: "PartsList"].each { Integer attr, String label ->
            String key = diagnosticPath(ep, 0x001D, attr)
            pending[key] = "Descriptor." + label
            requests.add(matter.readAttributes([matter.attributePath(ep, 0x001D, attr)]))
        }
    }
    DIAGNOSTIC_FAN_ATTRIBUTES.each { Integer attr, String label ->
        String key = diagnosticPath(0x02, 0x0202, attr)
        pending[key] = "FanControl." + label
        requests.add(matter.readAttributes([matter.attributePath(0x02, 0x0202, attr)]))
    }
    DIAGNOSTIC_LIGHT_ATTRIBUTES.each { Integer cluster, Map attrs ->
        Map reads = [:]
        reads.putAll(attrs)
        reads.putAll([0xFFF8: "GeneratedCommandList", 0xFFF9: "AcceptedCommandList",
                      0xFFFB: "AttributeList", 0xFFFC: "FeatureMap", 0xFFFD: "ClusterRevision"])
        reads.each { Integer attr, String label ->
            pending[diagnosticPath(0x01, cluster, attr)] = "Light." + label
            requests.add(matter.readAttributes([matter.attributePath(0x01, cluster, attr)]))
        }
    }
    startMatterDiagnostic(pending, requests, 35, "full fan/light capabilities")
}

void logMatterCapabilities() {
    Map results = state.matterQueryResults ?: [:]
    if (results.isEmpty()) {
        log.info "No saved Matter query results; run Query Matter Capabilities first."
        return
    }
    results.each { String key, Object result ->
        log.info "Matter saved " + key + " " + result
    }
}

private String diagnosticPath(Integer ep, Integer cluster, Integer attr) {
    return Integer.toHexString(ep).padLeft(2, '0').toUpperCase() + "/" +
        Integer.toHexString(cluster).padLeft(4, '0').toUpperCase() + "/" +
        Integer.toHexString(attr).padLeft(4, '0').toUpperCase()
}

// Hubitat's parsed scalar strings are hexadecimal; native Number values
// are already numeric. Never interpret an arbitrary structure as a scalar.
private Long diagnosticUnsigned(Object raw) {
    if (raw instanceof Number) return raw.longValue()
    if (!(raw instanceof String)) return null
    String text = raw.trim().replaceFirst('(?i)^0x', '')
    if (!(text ==~ /[0-9a-fA-F]{1,8}/)) return null
    return Long.parseLong(text, 16)
}


private boolean captureRawDeviceTypeList(String description) {
    if (description == null) return false
    def raw = description =~ /(?i)^read attr - endpoint:\s*([0-9a-f]{1,4}),\s*cluster:\s*0*1d,\s*attrId:\s*0+,\s*value:\s*([0-9a-f]+)\s*$/
    if (!raw.matches()) return false
    String endpoint = raw[0][1]
    String tlv = raw[0][2]
    Map report = [endpoint: endpoint, cluster: "001D", attrId: "0000",
                  value: tlv, encoding: "raw TLV (DeviceTypeList not decoded)"]
    if (!captureMatterDiagnostic(report) && logEnable) {
        log.debug "Descriptor DeviceTypeList endpoint=" + endpoint + " raw TLV=" + tlv
    }
    return true
}

private boolean captureMatterDiagnostic(Map report) {
    if ((state.matterQueryUntil ?: 0L) < now()) return false
    Long ep = diagnosticUnsigned(report.endpoint)
    Long cluster = diagnosticUnsigned(report.cluster)
    Long attr = diagnosticUnsigned(report.attrId)
    if (ep == null || cluster == null || attr == null) return false
    String key = diagnosticPath(ep.intValue(), cluster.intValue(), attr.intValue())
    Map pending = state.matterQueryPending ?: [:]
    Map results = state.matterQueryResults ?: [:]
    String label = pending[key] ?: results[key]?.label
    if (label == null) return false
    Map result = [label: label, value: report.value]
    if (report.encoding != null) result.encoding = report.encoding
    // Preserve reported errors separately from an attribute's value.
    if (report.containsKey("status")) result.status = report.status
    results[key] = result
    pending.remove(key)
    state.matterQueryResults = results
    state.matterQueryPending = pending
    log.info "Matter query " + key + " " + label + " value=" + report.value +
        (report.containsKey("status") ? " status=" + report.status : "") +
        (report.encoding != null ? " encoding=" + report.encoding : "")
    Long status = report.containsKey("status") ? diagnosticUnsigned(report.status) : 0L
    if (status == 0L && cluster == 0x0202L && attr == 0xFFFCL) {
        Long features = diagnosticUnsigned(report.value)
        if (features != null) {
            List names = []
            [0: "MultiSpeed", 1: "Auto", 2: "Rocking", 3: "Wind",
             4: "Step", 5: "AirflowDirection"].each { Integer bit, String name ->
                if ((features & (1L << bit)) != 0L) names.add(name)
            }
            log.info "Matter FanControl features: " + names +
                "; AirflowDirection advertised=" + ((features & 0x20L) != 0L) +
                ". A feature bit alone does not prove reversal works."
        }
    }
    if (status == 0L && cluster == 0x0202L && attr == 0x000BL) {
        Long direction = diagnosticUnsigned(report.value)
        log.info "Matter AirflowDirection readback: " +
            (direction == 0L ? "Forward" : direction == 1L ? "Reverse" : "unknown/null")
    }
    if (status == 0L) logDiagnosticReading(ep, cluster, attr, report.value)
    if (pending.isEmpty()) {
        unschedule("finishMatterQuery")
        finishMatterQuery()
    }
    // A matching report during this short query window is diagnostic-only:
    // do not pass complex lists, errors, or optional reads to legacy handlers.
    // Subscriptions use the same paths and may also be captured during the window.
    return true
}

void finishMatterQuery() {
    Map pending = state.matterQueryPending ?: [:]
    state.matterQueryUntil = 0L
    log.info "Matter query finished (" + (state.matterQueryScope ?: "diagnostics") + "): " + (state.matterQueryResults ?: [:]).size() +
        " paths returned a value or status. Saved results: Log Matter Capabilities."
    if (!pending.isEmpty()) {
        log.warn "Matter query paths without a parsed reply: " + pending +
            ". No reply does not establish that a feature is unsupported."
    }
}

//parsers
void parse(String description) {
    // Hubitat's parser throws on some Descriptor DeviceTypeList structures.
    // Keep the original TLV for diagnostics rather than treating it as a flat list.
    if (captureRawDeviceTypeList(description)) return

    if (logEnable) log.debug "descMap:${description}"
    Map descMap = matter.parseDescriptionAsMap(description)
    if (logEnable) log.debug "descMap:${descMap}"
    if (descMap == null || descMap.isEmpty()) return
    if (captureMatterDiagnostic(descMap)) return
    if (descMap.endpoint == "00") {
        switch (descMap.cluster) {
            case "001D" :
                if (descMap.attrId == "0003") { //Endpoint list
                    state.endpoints = descMap.value
                    if (logEnable) log.debug "parse(): Endpoints found on device ${descMap.value}"
                }
            break
        }
    } else {    
        switch (descMap.cluster) {
            case "001D" :
                if (descMap.attrId == "0001") { //list Clusters for endpoint
//                    state.endpointlist = [:]
                    List clusters = []                    
                    if (logEnable) log.debug "parse(): Cluster data found Endpoint:${descMap.endpoint}, Cluster returned${descMap.value}"
                    descMap.value.forEach{
                        count = it.length()
                        if (logEnable) log.debug "parse(): Processing cluster ${it} has length of ${it.length()} calculated to ${count}"
                        if (count == 2) {
                            clustCon = "00"+it
                            if (logEnable) log.debug "parse(): Processed as a length of 2 adding to ${clustCon}"
                        } else if (count == 3) {
                            clustCon = "0"+it
                            if (logEnable) log.debug "parse(): Processed as a length of 3 adding to ${clustCon}"
                        } else {
                            clustCon = it
                        }
                        clusters.add(clustCon)
                        if (logEnable) log.debug "parse(): Records to add to cluster list state value are ${clusters}"
                    }
                    if (logEnable) log.debug "parse(): Adding data for Endpoint ${descMap.endpoint} with cluster ${clusters}"
                    if (state.endpointlist == null) {
                        if (logEnable) log.debug "parse(): Endpoint list value is Null"
                        state.endpointlist = [:]
                        state.endpointlist.put(descMap.endpoint,clusters)
                    } else {    
                        if (logEnable) log.debug "parse(): Endpoint list value is not Null"
                        state.endpointlist.put(descMap.endpoint,clusters)
                    }
                }
                break
        case "0006" :
            device = getChildDevice("${device.deviceNetworkId}-${CT_ENDPOINT}")
            if (logEnable) log.debug "Parse(): Event to Child Light Device ${device}"
            device.parse(descMap) 
            break
        case "0000" :
            if (descMap.attrId == "4000") { //software build
                updateDataValue("softwareBuild",descMap.value ?: "unknown")
            }
            break
        case '0008' :   // LevelControl
            device = getChildDevice("${device.deviceNetworkId}-${CT_ENDPOINT}")
            if (logEnable) log.debug "Parse(): Event to Child Light Device ${device}"
            device.parse(descMap) 
            break
        case "0202" :
            if (descMap.attrId == "0000") { //fan speed
                sendFanModeEvent(descMap.value)
                if (logEnable) log.debug "parse(): Fan Event - Fan Speed ${descMap.value}"
            } else if (descMap.attrId == "0001") { //fan speed mode
                if (logEnable) log.debug "parse(): Fan Event - Fan speed mode ${descMap.value}"
            } else if (descMap.attrId == "0002") { //fan speed Percent Setting
                sendSpeedEvent(descMap.value) 
                if (logEnable) log.debug "parse(): Fan Event - Fan Speed  Percent ${descMap.value}"
            } else  if (descMap.attrId == "0003") { //fan speed Percent current
                if (logEnable) log.debug "parse(): Fan Event - Fan Speed Percent Curent ${descMap.value}"
            } else if (descMap.attrId == "0004") { //fan speed max (Don't expect to actually ever return in parse
                if (logEnable) log.debug "parse(): Fan Event - Fan Speed Max speed ${descMap.value}"
            } else if (descMap.attrId == "0005") { //fan speed setting
                if (logEnable) log.debug "parse(): Fan Event - Fan Speed setting ${descMap.value}"
            } else if (descMap.attrId == "0006") { //fan speed setting current
                if (logEnable) log.debug "parse(): Fan Event - Fan Speed current ${descMap.value}"
            } else if (descMap.attrId == "000A") { //WindSetting current
                sendWindMode(descMap.value)
                if (logEnable) log.debug "parse(): Fan Event - Wind Speed setting ${descMap.value}"
            } else  if (descMap.attrId == "000B") { //Airflow Direction
                if (logEnable) log.debug "parse(): Fan Event - Airflow Direction setting ${descMap.value}"
                sendFanDirEvent(descMap.value)
            } else {
                if (logEnable) log.debug "parse: skipped fan, attribute:${descMap.attrId}, value:${descMap.value}"
            }
//            gatherAttributesValuesInfo(descMap, FanClusterAttributes)
            break
        case '0300' :   // ColorControl
            device = getChildDevice("${device.deviceNetworkId}-${CT_ENDPOINT}")
            if (logEnable) log.debug "Parse(): Event to Child Light Device ${device}"
            device.parse(descMap) 
            break
        case '0402' :   // Temp Sensor
            if (logEnable) log.debug "parse: Temp Sensor Information, attribute:${descMap.attrId}, value:${descMap.value}"
            sendTempEvent(descMap.value)              
            break  
        case '0406' :   // Occupancy Sensor
                if (logEnable) log.debug "parse: Occupancy sensor Information, attribute:${descMap.attrId}, value:${descMap.value}"
            sendOccupancyEvent(descMap.value)
            break 
        default :
            if (logEnable) {
                log.debug "skipped:${descMap}"
            }
        }
    }
}

//events
private void sendFanModeEvent(String rawValue) {      
    Integer intValue = hexStrToUnsignedInt(rawValue) 
    
    switch(intValue) {
        case 0 :
            value = "off";
        break;
        case 1:
            value = "Low";
        break;
        case 2:
            value = "Medium";
        break;
        case 3:
            value = "High";
        break;
        case 4:
            value = "On";
        break;
        case 5:
            value = "Auto";
        break
    }
    
//    if (device.currentValue("switch") == value) return
    String descriptionText = "${device.displayName} Mode was set to ${value}"
    if (txtEnable) log.info descriptionText
    device = getChildDevice("${device.deviceNetworkId}-${FAN_ENDPOINT}")
    if (logEnable) log.debug "sendFanModeEvent(): Sending Fan mode event to ${device}"
    device.sendEvent(name:"Fan_Mode", value:value, descriptionText:descriptionText)
}

private void sendSpeedEvent(String rawValue) { 
    Integer intValue = hexStrToUnsignedInt(rawValue) 
    
    switch(true) {
        case intValue  > 91 :
            value = "speed 7";
        break;
        case intValue  > 75 :
            value = "speed 6";
        break;
        case intValue  > 58 :
            value = "speed 5";
        break;
        case intValue  > 42 :
            value = "speed 4";
        break;
        case intValue  > 25 :
            value = "speed 3";
        break;
        case intValue  > 9 :
            value = "speed 2";
        break;
        case intValue  > 0:
            value = "speed 1";
        break;
        default:
            value = "off"
    }
    
    String descriptionText = "${device.displayName} was set to speed ${value}"
    if (txtEnable) log.info descriptionText
    device = getChildDevice("${device.deviceNetworkId}-${FAN_ENDPOINT}") 
    device.setPrevSpeed(rawValue)
    if (logEnable) log.debug "sendSpeedEvent(): Sending Fan speed event to ${device}"
    device.sendEvent(name:"speed", value:value, descriptionText:descriptionText)
    device.sendEvent(name:"level", value:intValue, descriptionText:descriptionText)
    if (intValue == 0) {
        String descriptionTextoff = "${device.displayName} was turned off"
        device.sendEvent(name:"switch", value:"off", descriptionText:descriptionTextoff)
    } else {
        String descriptionTexton = "${device.displayName} was turned on"
        device.sendEvent(name:"switch", value:"on", descriptionText:descriptionTexton)
    }
}

private void sendFanDirEvent(String rawValue) {
    if (rawValue == "00") {
        String descriptionText = "${device.displayName} airFlow direction is forward direction"
        if (txtEnable) log.info descriptionText
        device = getChildDevice("${device.deviceNetworkId}-${FAN_ENDPOINT}")
        if (logEnable) log.debug "sendFanDirEvent(): Sending Fan direction event to ${device}"
        device.sendEvent(name:"Airflow_Direction", value:"forward", descriptionText:descriptionText)
    } else if (rawValue == "01"){
        String descriptionText = "${device.displayName} airFlow direction is reverse direction"
        if (txtEnable) log.info descriptionText
        device = getChildDevice("${device.deviceNetworkId}-${FAN_ENDPOINT}")
        if (logEnable) log.debug "sendFanDirEvent(): Sending Fan direction event to ${device}"
        device.sendEvent(name:"Airflow_Direction", value:"reverse", descriptionText:descriptionText)
    }
}

private void sendWindMode(String rawValue) {
    if (rawValue == "00") {
        String descriptionText = "${device.displayName} wind mode is Normal"
        if (txtEnable) log.info descriptionText
        device = getChildDevice("${device.deviceNetworkId}-${FAN_ENDPOINT}")
        if (logEnable) log.debug "sendWindMode(): Sending Wind Mode event to ${device}"
        device.sendEvent(name:"windMode", value:"Normal", descriptionText:descriptionText)
    } else if (rawValue == "02"){
        String descriptionText = "${device.displayName} wind mode is whoosh"
        if (txtEnable) log.info descriptionText
        device = getChildDevice("${device.deviceNetworkId}-${FAN_ENDPOINT}")
        if (logEnable) log.debug "sendWindMode(): Sending Wind Mode event to ${device}"
        device.sendEvent(name:"windMode", value:"Whoosh", descriptionText:descriptionText)
    }
}

private void sendSwitchEvent(String rawValue) {
    String value = rawValue == "01" ? "on" : "off"
    if (device.currentValue("switch") == value) return
    String descriptionText = "${device.displayName} was turned ${value}"
    if (txtEnable) log.info descriptionText
    device = getChildDevice("${device.deviceNetworkId}-${CT_ENDPOINT}")
    if (logEnable) log.debug "sendSwitchEvent(): Sending Switch event to ${device}"
    device.sendEvent(name:"switch", value:value, descriptionText:descriptionText)
}

private void sendOccupancyEvent(String rawValue) {
    Integer value = hexStrToUnsignedInt(rawValue)
    if (logEnable) log.debug "Ocupancy value provided is ${rawValue} converted is ${value}"
    if (value == 1) {
        String descriptionText = "${device.displayName} is present"
        if (txtEnable) log.info descriptionText
        device = getChildDevice("${device.deviceNetworkId}-${OCCUPANCY_ENDPOINT}")
        if (logEnable) log.debug "sendOccupancyEvent(): Sending occupancy event to ${device}"
        device.sendEvent(name:"presence", value:"present", descriptionText:descriptionText)
    } else {
        String descriptionText = "${device.displayName} is not present"
        if (txtEnable) log.info descriptionText
        device = getChildDevice("${device.deviceNetworkId}-${OCCUPANCY_ENDPOINT}")
        if (logEnable) log.debug "sendOccupancyEvent(): Sending occupancy event to ${device}"
        device.sendEvent(name:"presence", value:"not present", descriptionText:descriptionText)
    }
}

private void sendTempEvent(String rawValue) {
    Integer value = hexStrToUnsignedInt(rawValue)
    tempValue = ((value/100)*1.8+32)
    String descriptionText = "${device.displayName} temperature is ${tempValue}"
    if (txtEnable) log.info descriptionText
    device = getChildDevice("${device.deviceNetworkId}-${TEMP_ENDPOINT}")
    if (logEnable) log.debug "sendTempEvent(): Sending temperature event to ${device}"
    device.sendEvent(name:"temperature", value:tempValue, descriptionText:descriptionText, unit: "")
}

private void sendLevelEvent(String rawValue) {
    Integer value = Math.round(hexStrToUnsignedInt(rawValue) / 2.55)
    if (value == 0 || value == device.currentValue("level")) return
    String descriptionText = "${device.displayName} level was set to ${value}%"
    if (txtEnable) log.info descriptionText
    device = getChildDevice("${device.deviceNetworkId}-${CT_ENDPOINT}")
    if (logEnable) log.debug "sendLevelEvent(): Sending level event to ${device}"
    device.sendEvent(name:"level", value:value, descriptionText:descriptionText, unit: "%")
}

private void sendHueEvent(String rawValue, Boolean presetColor = false) {
    Integer value = hex254ToInt100(rawValue)
    if (device.currentValue("hue") != value ) {
    sendRGBNameEvent(value)
    String descriptionText = "${device.displayName} hue was set to ${value}%"
    if (txtEnable) log.info descriptionText
    sendEvent(name: "colorMode", value: "RGB")
    sendEvent(name:"hue", value:value, descriptionText:descriptionText, unit: "%")
    }   
}

private void sendSaturationEvent(String rawValue, Boolean presetColor = false) {
    Integer value = hex254ToInt100(rawValue)
    if (device.currentValue("saturation") != value ) {
    sendRGBNameEvent(null,value)
    String descriptionText = "${device.displayName} saturation was set to ${value}%"
    if (txtEnable) log.info descriptionText
    sendEvent(name: "colorMode", value: "RGB")
    sendEvent(name:"saturation", value:value, descriptionText:descriptionText, unit: "%")
    }
}

private void sendRGBNameEvent(hue, sat = null){
    String genericName
    if (device.currentValue("saturation") == 0) {
        genericName = "White"
    } else if (hue == null) {
        return
    } else {
        genericName = colorRGBName.find{k , v -> hue < k}.value
    }
    if (genericName == device.currentValue("colorName")) return
    String descriptionText = "${device.displayName} color is ${genericName}"
    if (txtEnable) log.info descriptionText    
    sendEvent(name: "colorName", value: genericName ,descriptionText: descriptionText)
}

private void sendCTEvent(String rawValue, Boolean presetColor = false) { 
    if ((hexStrToUnsignedInt(rawValue)) != 0 ) {
        value = (Math.round(10000/(hexStrToUnsignedInt(rawValue))))*100
        if (value != device.currentValue("colorTemperature")) {
            String descriptionText = "${device.displayName} ColorTemp was set to ${value}K" 
        if (txtEnable) log.info descriptionText
        device = getChildDevice("${device.deviceNetworkId}-${CT_ENDPOINT}")
        device.sendEvent(name:"colorTemperature", value:value, descriptionText:descriptionText, unit: "K")
        device.sendEvent(name: "colorMode", value: "CT") 
        }
    }
}

void configure() {
    log.warn "configure..."
    sendToDevice(cleanSubscribeCmd())
    unschedule()
}

//lifecycle commands
void updated(){
    updateDataValue("driverVersion", DRIVER_VERSION)
    log.info "updated..."
    log.warn "debug logging is: ${logEnable == true}"
    log.warn "description logging is: ${txtEnable == true}"
    if (logEnable) runIn(1800,logsOff)
}

void installed(){
    updateDataValue("driverVersion", DRIVER_VERSION)
    if (debugLog) {log.warn "installed(): Driver Installed"}
    sendToDevice(getEndpoints())
    pauseExecution(3000)
    sendToDevice(getClusters())
    addFanDeviceHelper()
    addLightDeviceHelper()
//    addTempDeviceHelper()
//    addOccupyDeviceHelper()
    pauseExecution(3000)
    initialize()
}

void initialize() {
    updateDataValue("driverVersion", DRIVER_VERSION)
    log.info "initialize..."
    sendToDevice(getEndpoints())
    pauseExecution(1000)
    sendToDevice(getClusters())

    log.info "Initialize(): Initiated clean Subscribe"
    sendToDevice(cleanSubscribeCmd())
    List childDNI = getChildDevices().deviceNetworkId
    log.info "Initialize(): Child DNI's are ${childDNI}"
    log.info "Initialize(): Calculated fan DNI is: "+"${device.deviceNetworkId}-${FAN_ENDPOINT}"
    if (childDNI.contains("${device.deviceNetworkId}-${FAN_ENDPOINT}") == false) {
        addFanDeviceHelper()
    }
    log.info "Initialize(): Calculated CT DNI is: "+"${device.deviceNetworkId}-${CT_ENDPOINT}"
    if (childDNI.contains("${device.deviceNetworkId}-${CT_ENDPOINT}") == false) {
        addLightDeviceHelper()
    }
/*    log.info "Initialize(): Calculated Temperature DNI is: "+"${device.deviceNetworkId}-${TEMP_ENDPOINT}"
    def tempDNI = device.deviceNetworkId+'-'+TEMP_ENDPOINT
    if (childDNI.contains(tempDNI) == false) {
        addTempDeviceHelper()
    }
    log.info "Initialize(): Calculated Occupancy DNI is: "+"${device.deviceNetworkId}-${OCCUPANCY_ENDPOINT}"
    def String occDNI = device.deviceNetworkId+'-'+OCCUPANCY_ENDPOINT
    if (childDNI.contains(occDNI) == false) {
        addOccupyDeviceHelper()
    } */
    if (logEnable) log.debug "initialize() Endpoints are ${endpoints}"
}

void refresh() {
    if (logEnable) log.debug "refresh()"
    sendToDevice(refreshCmd())
}

String getEndpoints() {
    List<Map<String, String>> attributePaths = []
    
        attributePaths.add(matter.attributePath(0x00, 0x001D, 0x0003))         // Descriptor to list endpoints
    
    String cmd = matter.readAttributes(attributePaths)
    return cmd
}

String getClusters() {
    List<Map<String, String>> attributePaths = []
    
    state.endpoints.forEach {
        attributePaths.add(matter.attributePath(it, 0x001D, 0x0001))           // Descriptor to list cluster for a endpoint
    }
        
    String cmd = matter.readAttributes(attributePaths)
    return cmd
}

String refreshCmd() {
    List<Map<String, String>> attributePaths = []
    
//        attributePaths.add(matter.attributePath(0x00, 0x001D, 0x0003))         // Descriptor to list endpoints
        attributePaths.add(matter.attributePath(0x02, 0x0202, 0x0000))         // FanMode
        attributePaths.add(matter.attributePath(0x02, 0x0202, 0x0002))         // PercentSetting
        attributePaths.add(matter.attributePath(0x02, 0x0202, 0x0003))         // PercentCurrent
        attributePaths.add(matter.attributePath(0x02, 0x0202, 0x000A))         // WindSetting
        attributePaths.add(matter.attributePath(0x02, 0x0202, 0x000B))         // AirflowDirectionEnum
        attributePaths.add(matter.attributePath(0x01, 0x0003, 0x0000))         
        attributePaths.add(matter.attributePath(0x01, 0x0003, 0x0001))                        // Power Configuration Cluster : Status
    
        attributePaths.add(matter.attributePath(0x01, 0x0006, 0x0000))
        attributePaths.add(matter.attributePath(0x01, 0x0008, 0x0000))
        attributePaths.add(matter.attributePath(0x01, 0x0300, 0x0000))
        attributePaths.add(matter.attributePath(0x01, 0x0300, 0x0001))
        attributePaths.add(matter.attributePath(0x01, 0x0300, 0x0007))
//        attributePaths.add(matter.attributePath(0x02, 0x0300, 0x0008)) 
   
//        attributePaths.add(matter.attributePath(0x04, 0x0402, 0x0000))        //Temperature mesurement
//        attributePaths.add(matter.attributePath(0x06, 0x0406, 0x0000))        //Occupancy Value
    
    String cmd = matter.readAttributes(attributePaths)
    return cmd
}

String subscribeCmd() {
    List<Map<String, String>> attributePaths = []
    String cmd = ''
    
        attributePaths.add(matter.attributePath(0x02, 0x0202, 0x00))
        attributePaths.add(matter.attributePath(0x02, 0x0202, 0x02))
        attributePaths.add(matter.attributePath(0x02, 0x0202, 0x03))
        attributePaths.add(matter.attributePath(0x02, 0x0202, 0x0A))
        attributePaths.add(matter.attributePath(0x02, 0x0202, 0x0B))
	
  //      attributePaths.add(matter.attributePath(0x01, 0x0005, 0x01))
        attributePaths.add(matter.attributePath(0x01, 0x0006, 0x00))
        attributePaths.add(matter.attributePath(0x01, 0x0008, 0x00))
        attributePaths.add(matter.attributePath(0x01, 0x0300, 0x00))
        attributePaths.add(matter.attributePath(0x01, 0x0300, 0x01))
        attributePaths.add(matter.attributePath(0x01, 0x0300, 0x07))
        attributePaths.add(matter.attributePath(0x01, 0x0300, 0x08))
    
//        attributePaths.add(matter.attributePath(0x04, 0x0402, 0x00))
//        attributePaths.add(matter.attributePath(0x06, 0x0406, 0x00))
    
        cmd = matter.subscribe(0, 0xFFFF, attributePaths)

    return cmd
}

// availabe from HE platform version [2.3.9.186]
String cleanSubscribeCmd() {
    List<Map<String, String>> attributePaths = [] 
    
   String cmd = ''
    
    attributePaths.add(matter.attributePath(0x02, 0x0202, 0x00))
    attributePaths.add(matter.attributePath(0x02, 0x0202, 0x02))
    attributePaths.add(matter.attributePath(0x02, 0x0202, 0x03))
    attributePaths.add(matter.attributePath(0x02, 0x0202, 0x0A))
    attributePaths.add(matter.attributePath(0x02, 0x0202, 0x0B))
	
//    attributePaths.add(matter.attributePath(0x02, 0x0005, 0x01))
    attributePaths.add(matter.attributePath(0x01, 0x0006, 0x00))
    attributePaths.add(matter.attributePath(0x01, 0x0008, 0x00))
    attributePaths.add(matter.attributePath(0x01, 0x0300, 0x00))
    attributePaths.add(matter.attributePath(0x01, 0x0300, 0x01))
    attributePaths.add(matter.attributePath(0x01, 0x0300, 0x07))
    attributePaths.add(matter.attributePath(0x01, 0x0300, 0x08))
    
//    attributePaths.add(matter.attributePath(0x04, 0x0402, 0x00))
//    attributePaths.add(matter.attributePath(0x06, 0x0406, 0x00))
    
    return matter.cleanSubscribe(0, 0xFFFF, attributePaths)
}

void logsOff(){
    log.warn "debug logging disabled..."
    device.updateSetting("logEnable",[value:"false",type:"bool"])
}

Integer hex254ToInt100(String value) {
    return Math.round(hexStrToUnsignedInt(value) / 2.54)
}

String int100ToHex254(value) {
    return intToHexStr(Math.round(value * 2.54))
}


void sendToDevice(List<String> cmds, Integer delay = 300) {
    sendHubCommand(new hubitat.device.HubMultiAction(commands(cmds, delay), hubitat.device.Protocol.MATTER))
}

void sendToDevice(String cmd, Integer delay = 300) {
    sendHubCommand(new hubitat.device.HubAction(cmd, hubitat.device.Protocol.MATTER))
}

List<String> commands(List<String> cmds, Integer delay = 300) {
    return delayBetween(cmds.collect { it }, delay)
}

//
// Create Child Devices
//

void addFanDeviceHelper() {
	//Driver Settings
	Map deviceType = [namespace:"Mavrrick", typeName: "Altitude Dragonfly Fan"]
	Map deviceTypeBak = [:]
	String devModel = deviceModel
    String dni = "${device.deviceNetworkId}-${FAN_ENDPOINT}"
	Map properties = [endpointId: FAN_ENDPOINT, label: "Altitude Dragonfly Fan"]
	if (debugLog) "Creating Child Fan Device"

	def childDev
	try {
		childDev = addChildDevice(deviceType.namespace, deviceType.typeName, dni, properties)
	}
	catch (e) {
		log.warn "The '${deviceType}' driver failed"
		if (deviceTypeBak) {
			logWarn "Defaulting to '${deviceTypeBak}' instead"
			childDev = addChildDevice(deviceTypeBak.namespace, deviceTypeBak.typeName, dni, properties)
		}
	}
}

void addLightDeviceHelper() {
	//Driver Settings
	Map deviceType = [namespace:"Mavrrick", typeName: "Altitude Dragonfly Light"]
	Map deviceTypeBak = [:]
	String devModel = deviceModel
    String dni = "${device.deviceNetworkId}-${CT_ENDPOINT}"
	Map properties = [endpointId: CT_ENDPOINT, label: "Altitude Dragonfly Light"]
	if (debugLog) "Creating Child Light Device"

	def childDev
	try {
		childDev = addChildDevice(deviceType.namespace, deviceType.typeName, dni, properties)
	}
	catch (e) {
		log.warn "The '${deviceType}' driver failed"
		if (deviceTypeBak) {
			logWarn "Defaulting to '${deviceTypeBak}' instead"
			childDev = addChildDevice(deviceTypeBak.namespace, deviceTypeBak.typeName, dni, properties)
		}
	}
}

/*
void addTempDeviceHelper() {
	//Driver Settings
	Map deviceType = [namespace:"Mavrrick", typeName: "BAF Haiku H/I Temprature - Child"]
	Map deviceTypeBak = [:]
	String devModel = deviceModel
    String dni = "${device.deviceNetworkId}-${TEMP_ENDPOINT}"
	Map properties = [endpointId: TEMP_ENDPOINT, label: "BAF Haiku H/I Temprature - Child"]
	if (debugLog) "Creating Child Light Device"

	def childDev
	try {
		childDev = addChildDevice(deviceType.namespace, deviceType.typeName, dni, properties)
	}
	catch (e) {
		log.warn "The '${deviceType}' driver failed"
		if (deviceTypeBak) {
			logWarn "Defaulting to '${deviceTypeBak}' instead"
			childDev = addChildDevice(deviceTypeBak.namespace, deviceTypeBak.typeName, dni, properties)
		}
	}
}

void addOccupyDeviceHelper() {
	//Driver Settings
	Map deviceType = [namespace:"Mavrrick", typeName: "BAF Haiku H/I Occupancy - Child"]
	Map deviceTypeBak = [:]
	String devModel = deviceModel
    String dni = "${device.deviceNetworkId}-${OCCUPANCY_ENDPOINT}"
	Map properties = [endpointId: OCCUPANCY_ENDPOINT, label: "BAF Haiku H/I Occupancy - Child"]
	if (debugLog) "Creating Child Light Device"

	def childDev
	try {
		childDev = addChildDevice(deviceType.namespace, deviceType.typeName, dni, properties)
	}
	catch (e) {
		log.warn "The '${deviceType}' driver failed"
		if (deviceTypeBak) {
			logWarn "Defaulting to '${deviceTypeBak}' instead"
			childDev = addChildDevice(deviceTypeBak.namespace, deviceTypeBak.typeName, dni, properties)
		}
	}
} */
