package io.github.seijikohara.femto.data.music.library.renderer

import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import java.net.URI
import javax.xml.parsers.DocumentBuilderFactory

internal data class RendererState(
    val uri: String = "",
    val metadata: String = "",
    val nextUri: String = "",
    val nextMetadata: String = "",
    val transportState: String = "NO_MEDIA_PRESENT",
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val volume: Int = 50,
    val muted: Boolean = false,
)

internal data class RendererMedia(
    val uri: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val artworkUri: String? = null,
    val durationMs: Long? = null,
)

internal sealed interface RendererCommand {
    data class SetUri(
        val uri: String,
        val metadata: String,
        val media: RendererMedia,
    ) : RendererCommand

    data class SetNextUri(
        val uri: String,
        val metadata: String,
        val media: RendererMedia?,
    ) : RendererCommand

    data object Play : RendererCommand

    data object Pause : RendererCommand

    data object Stop : RendererCommand

    data object Next : RendererCommand

    data object Previous : RendererCommand

    data class Seek(
        val positionMs: Long,
    ) : RendererCommand

    data class SetVolume(
        val volume: Int,
    ) : RendererCommand

    data class SetMute(
        val muted: Boolean,
    ) : RendererCommand
}

internal data class RendererReply(
    val status: Int,
    val body: String,
)

/** UPnP AV 1 wire format only. The owner serializes commands and supplies a current player snapshot. */
internal class RendererProtocol(
    val name: String,
    val uuid: String,
) {
    fun commandFailed(): RendererReply = fault(501)

    fun document(path: String): String? =
        when (path) {
            "/description.xml" -> description()
            else -> Services.firstOrNull { path == "/${it.name}/scpd.xml" }?.scpd()
        }

    fun invoke(
        path: String,
        body: String,
        state: RendererState,
        command: (RendererCommand) -> Boolean,
    ): RendererReply =
        try {
            val service = Services.firstOrNull { path == "/${it.name}/control" } ?: throw ProtocolFault(401)
            val envelope = parseXml(body)
            requireProtocol(envelope.localName == "Envelope" && envelope.namespaceURI == SOAP_NAMESPACE)
            val soapBody = envelope.children().singleOrNull {
                it.localName == "Body" && it.namespaceURI == SOAP_NAMESPACE
            }
            val action = soapBody?.children()?.singleOrNull() ?: throw ProtocolFault(402)
            val spec = service.actions.firstOrNull { it.name == action.localName } ?: throw ProtocolFault(401)
            requireProtocol(action.namespaceURI == service.type)
            val arguments = action.children()
            requireProtocol(arguments.map { it.localName }.toSet() == spec.inputs.map { it.name }.toSet())
            requireProtocol(arguments.size == spec.inputs.size && arguments.all { it.children().isEmpty() })
            val values = arguments.associate { it.localName to it.textContent }
            if ("InstanceID" in values) {
                requireProtocol(
                    values["InstanceID"]?.toLongOrNull() == 0L,
                    if (service.name == "AVTransport") 718 else 702,
                )
            }
            if ("Channel" in values) requireProtocol(values["Channel"] == "Master", 402)
            val result = execute(service.name, spec.name, values, state, command)
            RendererReply(
                200,
                soap("<u:${spec.name}Response xmlns:u=\"${service.type}\">${fields(result)}</u:${spec.name}Response>"),
            )
        } catch (fault: ProtocolFault) {
            fault(fault.code)
        } catch (_: Exception) {
            fault(402)
        }

    /** GENA propertyset body. LastChange contains an escaped AVT/RCS event document, per UPnP AV. */
    fun event(
        path: String,
        state: RendererState,
    ): String? =
        when (path) {
            "/AVTransport/event" -> propertySet(
                "LastChange" to lastChange(
                    "AVT",
                    listOf(
                        "TransportState" to state.transportState,
                        "TransportStatus" to "OK",
                        "TransportPlaySpeed" to "1",
                        "CurrentPlayMode" to "NORMAL",
                        "AVTransportURI" to state.uri,
                        "AVTransportURIMetaData" to state.metadata,
                        "NextAVTransportURI" to state.nextUri,
                        "NextAVTransportURIMetaData" to state.nextMetadata,
                        "CurrentTrackURI" to state.uri,
                        "CurrentTrackMetaData" to state.metadata,
                        "CurrentTrack" to trackCount(state),
                        "NumberOfTracks" to trackCount(state),
                        "CurrentTrackDuration" to time(state.durationMs),
                        "CurrentMediaDuration" to time(state.durationMs),
                        "CurrentTransportActions" to transportActions(state),
                    ),
                ),
            )

            "/RenderingControl/event" -> propertySet(
                "LastChange" to "<Event xmlns=\"urn:schemas-upnp-org:metadata-1-0/RCS/\"><InstanceID val=\"0\">" +
                    "<Volume channel=\"Master\" val=\"${state.volume.coerceIn(0, 100)}\"/>" +
                    "<Mute channel=\"Master\" val=\"${if (state.muted) 1 else 0}\"/></InstanceID></Event>",
            )

            "/ConnectionManager/event" -> propertySet(
                "SourceProtocolInfo" to "",
                "SinkProtocolInfo" to SinkProtocols,
                "CurrentConnectionIDs" to "0",
            )

            else -> null
        }

    private fun description(): String =
        XML_HEADER +
            "<root xmlns=\"urn:schemas-upnp-org:device-1-0\">" +
            "<specVersion><major>1</major><minor>0</minor></specVersion><device>" +
            fields(
                listOf(
                    "deviceType" to "urn:schemas-upnp-org:device:MediaRenderer:1",
                    "friendlyName" to name,
                    "manufacturer" to "Goodmiles",
                    "modelName" to "Goodmiles Cabin",
                    "UDN" to "uuid:$uuid",
                ),
            ) + "<serviceList>" + Services.joinToString("") {
                "<service>" + fields(
                    listOf(
                        "serviceType" to it.type,
                        "serviceId" to "urn:upnp-org:serviceId:${it.name}",
                        "SCPDURL" to "/${it.name}/scpd.xml",
                        "controlURL" to "/${it.name}/control",
                        "eventSubURL" to "/${it.name}/event",
                    ),
                ) + "</service>"
            } + "</serviceList></device></root>"

    private fun execute(
        service: String,
        action: String,
        arguments: Map<String, String>,
        state: RendererState,
        command: (RendererCommand) -> Boolean,
    ): List<Pair<String, String>> =
        when (service) {
            "AVTransport" -> transport(action, arguments, state, command)
            "RenderingControl" -> rendering(action, arguments, state, command)
            else -> connection(action, arguments)
        }

    private fun transport(
        action: String,
        args: Map<String, String>,
        state: RendererState,
        command: (RendererCommand) -> Boolean,
    ): List<Pair<String, String>> =
        when (action) {
            "SetAVTransportURI", "SetNextAVTransportURI" -> {
                val next = action == "SetNextAVTransportURI"
                val uri = args.getValue(if (next) "NextURI" else "CurrentURI")
                val metadata = args.getValue(if (next) "NextURIMetaData" else "CurrentURIMetaData")
                requireProtocol(uri.isEmpty() || httpUri(uri), 716)
                val media = media(uri, metadata)
                val update = if (next) {
                    RendererCommand.SetNextUri(uri, metadata, media.takeIf { uri.isNotEmpty() })
                } else {
                    RendererCommand.SetUri(uri, metadata, media)
                }
                accept(update, command)
            }

            "Play" -> {
                requireProtocol(args["Speed"] == "1", 717)
                requireProtocol(state.uri.isNotEmpty(), 701)
                accept(RendererCommand.Play, command)
            }

            "Pause" -> {
                accept(RendererCommand.Pause, command)
            }

            "Stop" -> {
                accept(RendererCommand.Stop, command)
            }

            "Next" -> {
                accept(RendererCommand.Next, command)
            }

            "Previous" -> {
                accept(RendererCommand.Previous, command)
            }

            "Seek" -> {
                requireProtocol(args["Unit"] in setOf("REL_TIME", "ABS_TIME"), 710)
                val position = parseTime(args.getValue("Target")) ?: throw ProtocolFault(711)
                requireProtocol(state.uri.isNotEmpty(), 701)
                requireProtocol(state.durationMs <= 0 || position <= state.durationMs, 711)
                accept(RendererCommand.Seek(position), command)
            }

            "GetTransportInfo" -> {
                listOf(
                    "CurrentTransportState" to state.transportState,
                    "CurrentTransportStatus" to "OK",
                    "CurrentSpeed" to "1",
                )
            }

            "GetPositionInfo" -> {
                listOf(
                    "Track" to trackCount(state),
                    "TrackDuration" to time(state.durationMs),
                    "TrackMetaData" to state.metadata,
                    "TrackURI" to state.uri,
                    "RelTime" to time(state.positionMs),
                    "AbsTime" to time(state.positionMs),
                    "RelCount" to "2147483647",
                    "AbsCount" to "2147483647",
                )
            }

            "GetMediaInfo" -> {
                listOf(
                    "NrTracks" to trackCount(state),
                    "MediaDuration" to time(state.durationMs),
                    "CurrentURI" to state.uri,
                    "CurrentURIMetaData" to state.metadata,
                    "NextURI" to state.nextUri,
                    "NextURIMetaData" to state.nextMetadata,
                    "PlayMedium" to "NETWORK",
                    "RecordMedium" to "NOT_IMPLEMENTED",
                    "WriteStatus" to "NOT_IMPLEMENTED",
                )
            }

            "GetDeviceCapabilities" -> {
                listOf(
                    "PlayMedia" to "NETWORK",
                    "RecMedia" to "NOT_IMPLEMENTED",
                    "RecQualityModes" to "NOT_IMPLEMENTED",
                )
            }

            "GetTransportSettings" -> {
                listOf("PlayMode" to "NORMAL", "RecQualityMode" to "NOT_IMPLEMENTED")
            }

            "GetCurrentTransportActions" -> {
                listOf("Actions" to transportActions(state))
            }

            else -> {
                requireProtocol(args["NewPlayMode"] == "NORMAL", 712)
                emptyList()
            }
        }

    private fun rendering(
        action: String,
        args: Map<String, String>,
        state: RendererState,
        command: (RendererCommand) -> Boolean,
    ): List<Pair<String, String>> =
        when (action) {
            "GetVolume" -> {
                listOf("CurrentVolume" to state.volume.coerceIn(0, 100).toString())
            }

            "SetVolume" -> {
                val volume = args.getValue("DesiredVolume").toIntOrNull() ?: throw ProtocolFault(402)
                requireProtocol(volume in 0..100)
                accept(RendererCommand.SetVolume(volume), command)
            }

            "GetMute" -> {
                listOf("CurrentMute" to if (state.muted) "1" else "0")
            }

            "SetMute" -> {
                accept(
                    RendererCommand.SetMute(
                        when (args.getValue("DesiredMute")) {
                            "1", "true", "yes" -> true
                            "0", "false", "no" -> false
                            else -> throw ProtocolFault(402)
                        },
                    ),
                    command,
                )
            }

            "ListPresets" -> {
                listOf("CurrentPresetNameList" to "FactoryDefaults")
            }

            else -> {
                requireProtocol(args["PresetName"] == "FactoryDefaults", 701)
                accept(RendererCommand.SetVolume(50), command)
                accept(RendererCommand.SetMute(false), command)
            }
        }

    private fun connection(
        action: String,
        args: Map<String, String>,
    ): List<Pair<String, String>> =
        when (action) {
            "GetProtocolInfo" -> {
                listOf("Source" to "", "Sink" to SinkProtocols)
            }

            "GetCurrentConnectionIDs" -> {
                listOf("ConnectionIDs" to "0")
            }

            else -> {
                requireProtocol(args["ConnectionID"]?.toIntOrNull() == 0, 706)
                listOf(
                    "RcsID" to "0",
                    "AVTransportID" to "0",
                    "ProtocolInfo" to "",
                    "PeerConnectionManager" to "",
                    "PeerConnectionID" to "-1",
                    "Direction" to "Input",
                    "Status" to "OK",
                )
            }
        }
}

private const val SOAP_NAMESPACE = "http://schemas.xmlsoap.org/soap/envelope/"
private const val XML_HEADER = "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
private val SinkProtocols = listOf(
    "audio/mpeg",
    "audio/mp4",
    "audio/aac",
    "audio/flac",
    "audio/x-flac",
    "audio/wav",
    "audio/x-wav",
    "audio/ogg",
    "application/ogg",
    "application/vnd.apple.mpegurl",
    "application/x-mpegURL",
).joinToString(",") { "http-get:*:$it:*" }

private data class Argument(
    val name: String,
    val variable: String,
)

private data class Action(
    val name: String,
    val inputs: List<Argument>,
    val outputs: List<Argument> = emptyList(),
)

private data class Variable(
    val name: String,
    val type: String = "string",
    val allowed: List<String> = emptyList(),
)

private data class Service(
    val name: String,
    val actions: List<Action>,
    val variables: List<Variable>,
) {
    val type: String get() = "urn:schemas-upnp-org:service:$name:1"

    fun scpd(): String =
        XML_HEADER +
            "<scpd xmlns=\"urn:schemas-upnp-org:service-1-0\">" +
            "<specVersion><major>1</major><minor>0</minor></specVersion><actionList>" +
            actions.joinToString("") { action ->
                "<action><name>${action.name}</name>" + if (action.inputs.isEmpty() && action.outputs.isEmpty()) {
                    "</action>"
                } else {
                    "<argumentList>" +
                        listOf("in" to action.inputs, "out" to action.outputs).joinToString("") { (direction, args) ->
                            args.joinToString("") {
                                "<argument><name>${it.name}</name><direction>$direction</direction>" +
                                    "<relatedStateVariable>${it.variable}</relatedStateVariable></argument>"
                            }
                        } + "</argumentList></action>"
                }
            } + "</actionList><serviceStateTable>" + variables.joinToString("") {
                val evented = it.name == "LastChange" || (name == "ConnectionManager" && !it.name.startsWith("A_ARG_"))
                "<stateVariable sendEvents=\"${if (evented) "yes" else "no"}\"><name>${it.name}</name>" +
                    "<dataType>${it.type}</dataType>" +
                    (
                        if (it.allowed.isEmpty()) {
                            ""
                        } else {
                            val entries = it.allowed.joinToString("") { value ->
                                "<allowedValue>${value.escapeXml()}</allowedValue>"
                            }
                            "<allowedValueList>$entries</allowedValueList>"
                        }
                    ) +
                    (
                        if (it.name == "Volume") {
                            "<allowedValueRange><minimum>0</minimum><maximum>100</maximum>" +
                                "<step>1</step></allowedValueRange>"
                        } else {
                            ""
                        }
                    ) +
                    "</stateVariable>"
            } + "</serviceStateTable></scpd>"
}

private fun arg(
    name: String,
    variable: String = name,
): Argument = Argument(name, variable)

private val Instance = arg("InstanceID", "A_ARG_TYPE_InstanceID")
private val Channel = arg("Channel", "A_ARG_TYPE_Channel")
private val Transport = Service(
    "AVTransport",
    listOf(
        Action(
            "SetAVTransportURI",
            listOf(
                Instance,
                arg(
                    "CurrentURI",
                    "AVTransportURI",
                ),
                arg(
                    "CurrentURIMetaData",
                    "AVTransportURIMetaData",
                ),
            ),
        ),
        Action(
            "SetNextAVTransportURI",
            listOf(
                Instance,
                arg(
                    "NextURI",
                    "NextAVTransportURI",
                ),
                arg(
                    "NextURIMetaData",
                    "NextAVTransportURIMetaData",
                ),
            ),
        ),
        Action("Play", listOf(Instance, arg("Speed", "TransportPlaySpeed"))),
        Action(
            "Pause",
            listOf(Instance),
        ),
        Action(
            "Stop",
            listOf(Instance),
        ),
        Action(
            "Next",
            listOf(Instance),
        ),
        Action(
            "Previous",
            listOf(Instance),
        ),
        Action("Seek", listOf(Instance, arg("Unit", "A_ARG_TYPE_SeekMode"), arg("Target", "A_ARG_TYPE_SeekTarget"))),
        Action("SetPlayMode", listOf(Instance, arg("NewPlayMode", "CurrentPlayMode"))),
        Action(
            "GetTransportInfo",
            listOf(Instance),
            listOf(
                arg(
                    "CurrentTransportState",
                    "TransportState",
                ),
                arg(
                    "CurrentTransportStatus",
                    "TransportStatus",
                ),
                arg(
                    "CurrentSpeed",
                    "TransportPlaySpeed",
                ),
            ),
        ),
        Action(
            "GetPositionInfo",
            listOf(Instance),
            listOf(
                arg(
                    "Track",
                    "CurrentTrack",
                ),
                arg(
                    "TrackDuration",
                    "CurrentTrackDuration",
                ),
                arg(
                    "TrackMetaData",
                    "CurrentTrackMetaData",
                ),
                arg(
                    "TrackURI",
                    "CurrentTrackURI",
                ),
                arg(
                    "RelTime",
                    "RelativeTimePosition",
                ),
                arg(
                    "AbsTime",
                    "AbsoluteTimePosition",
                ),
                arg(
                    "RelCount",
                    "RelativeCounterPosition",
                ),
                arg(
                    "AbsCount",
                    "AbsoluteCounterPosition",
                ),
            ),
        ),
        Action(
            "GetMediaInfo",
            listOf(Instance),
            listOf(
                arg(
                    "NrTracks",
                    "NumberOfTracks",
                ),
                arg(
                    "MediaDuration",
                    "CurrentMediaDuration",
                ),
                arg(
                    "CurrentURI",
                    "AVTransportURI",
                ),
                arg(
                    "CurrentURIMetaData",
                    "AVTransportURIMetaData",
                ),
                arg(
                    "NextURI",
                    "NextAVTransportURI",
                ),
                arg(
                    "NextURIMetaData",
                    "NextAVTransportURIMetaData",
                ),
                arg(
                    "PlayMedium",
                    "PlaybackStorageMedium",
                ),
                arg(
                    "RecordMedium",
                    "RecordStorageMedium",
                ),
                arg(
                    "WriteStatus",
                    "RecordMediumWriteStatus",
                ),
            ),
        ),
        Action(
            "GetDeviceCapabilities",
            listOf(Instance),
            listOf(
                arg(
                    "PlayMedia",
                    "PossiblePlaybackStorageMedia",
                ),
                arg(
                    "RecMedia",
                    "PossibleRecordStorageMedia",
                ),
                arg(
                    "RecQualityModes",
                    "PossibleRecordQualityModes",
                ),
            ),
        ),
        Action(
            "GetTransportSettings",
            listOf(Instance),
            listOf(
                arg(
                    "PlayMode",
                    "CurrentPlayMode",
                ),
                arg(
                    "RecQualityMode",
                    "CurrentRecordQualityMode",
                ),
            ),
        ),
        Action("GetCurrentTransportActions", listOf(Instance), listOf(arg("Actions", "CurrentTransportActions"))),
    ),
    listOf(
        Variable("LastChange"),
        Variable("A_ARG_TYPE_InstanceID", "ui4"),
        Variable("A_ARG_TYPE_SeekMode", allowed = listOf("REL_TIME", "ABS_TIME")),
        Variable("A_ARG_TYPE_SeekTarget"),
        Variable(
            "TransportState",
            allowed = listOf(
                "STOPPED",
                "PLAYING",
                "PAUSED_PLAYBACK",
                "TRANSITIONING",
                "NO_MEDIA_PRESENT",
            ),
        ),
        Variable(
            "TransportStatus",
            allowed = listOf(
                "OK",
                "ERROR_OCCURRED",
            ),
        ),
        Variable(
            "TransportPlaySpeed",
            allowed = listOf("1"),
        ),
        Variable(
            "CurrentPlayMode",
            allowed = listOf("NORMAL"),
        ),
        Variable(
            "CurrentTrack",
            "ui4",
        ),
        Variable(
            "NumberOfTracks",
            "ui4",
        ),
        Variable("RelativeCounterPosition", "i4"),
        Variable("AbsoluteCounterPosition", "i4"),
    ) + listOf(
        "AVTransportURI",
        "AVTransportURIMetaData",
        "NextAVTransportURI",
        "NextAVTransportURIMetaData",
        "CurrentTrackURI",
        "CurrentTrackMetaData",
        "CurrentTrackDuration",
        "CurrentMediaDuration",
        "RelativeTimePosition",
        "AbsoluteTimePosition",
        "PlaybackStorageMedium",
        "RecordStorageMedium",
        "RecordMediumWriteStatus",
        "PossiblePlaybackStorageMedia",
        "PossibleRecordStorageMedia",
        "PossibleRecordQualityModes",
        "CurrentRecordQualityMode",
        "CurrentTransportActions",
    ).map { Variable(it) },
)

private val Rendering = Service(
    "RenderingControl",
    listOf(
        Action("GetVolume", listOf(Instance, Channel), listOf(arg("CurrentVolume", "Volume"))),
        Action("SetVolume", listOf(Instance, Channel, arg("DesiredVolume", "Volume"))),
        Action("GetMute", listOf(Instance, Channel), listOf(arg("CurrentMute", "Mute"))),
        Action("SetMute", listOf(Instance, Channel, arg("DesiredMute", "Mute"))),
        Action("ListPresets", listOf(Instance), listOf(arg("CurrentPresetNameList", "PresetNameList"))),
        Action("SelectPreset", listOf(Instance, arg("PresetName", "A_ARG_TYPE_PresetName"))),
    ),
    listOf(
        Variable("LastChange"),
        Variable(
            "A_ARG_TYPE_InstanceID",
            "ui4",
        ),
        Variable(
            "A_ARG_TYPE_Channel",
            allowed = listOf("Master"),
        ),
        Variable(
            "Volume",
            "ui2",
        ),
        Variable(
            "Mute",
            "boolean",
        ),
        Variable("PresetNameList"),
        Variable(
            "A_ARG_TYPE_PresetName",
            allowed = listOf("FactoryDefaults"),
        ),
    ),
)

private val Connection = Service(
    "ConnectionManager",
    listOf(
        Action(
            "GetProtocolInfo",
            emptyList(),
            listOf(
                arg(
                    "Source",
                    "SourceProtocolInfo",
                ),
                arg(
                    "Sink",
                    "SinkProtocolInfo",
                ),
            ),
        ),
        Action("GetCurrentConnectionIDs", emptyList(), listOf(arg("ConnectionIDs", "CurrentConnectionIDs"))),
        Action(
            "GetCurrentConnectionInfo",
            listOf(
                arg(
                    "ConnectionID",
                    "A_ARG_TYPE_ConnectionID",
                ),
            ),
            listOf(
                arg(
                    "RcsID",
                    "A_ARG_TYPE_RcsID",
                ),
                arg(
                    "AVTransportID",
                    "A_ARG_TYPE_AVTransportID",
                ),
                arg(
                    "ProtocolInfo",
                    "A_ARG_TYPE_ProtocolInfo",
                ),
                arg(
                    "PeerConnectionManager",
                    "A_ARG_TYPE_ConnectionManager",
                ),
                arg(
                    "PeerConnectionID",
                    "A_ARG_TYPE_ConnectionID",
                ),
                arg(
                    "Direction",
                    "A_ARG_TYPE_Direction",
                ),
                arg(
                    "Status",
                    "A_ARG_TYPE_ConnectionStatus",
                ),
            ),
        ),
    ),
    listOf(
        Variable("SourceProtocolInfo"),
        Variable("SinkProtocolInfo"),
        Variable("CurrentConnectionIDs"),
        Variable(
            "A_ARG_TYPE_ConnectionID",
            "i4",
        ),
        Variable(
            "A_ARG_TYPE_RcsID",
            "i4",
        ),
        Variable(
            "A_ARG_TYPE_AVTransportID",
            "i4",
        ),
        Variable("A_ARG_TYPE_ProtocolInfo"),
        Variable("A_ARG_TYPE_ConnectionManager"),
        Variable(
            "A_ARG_TYPE_Direction",
            allowed = listOf("Input"),
        ),
        Variable(
            "A_ARG_TYPE_ConnectionStatus",
            allowed = listOf(
                "OK",
                "Unknown",
            ),
        ),
    ),
)

private val Services = listOf(Transport, Rendering, Connection)

private class ProtocolFault(
    val code: Int,
) : Exception()

private fun requireProtocol(
    condition: Boolean,
    code: Int = 402,
) {
    if (!condition) throw ProtocolFault(code)
}

private fun accept(
    command: RendererCommand,
    dispatch: (RendererCommand) -> Boolean,
): List<Pair<String, String>> {
    requireProtocol(runCatching { dispatch(command) }.getOrDefault(false), 501)
    return emptyList()
}

private fun fault(code: Int): RendererReply =
    RendererReply(
        500,
        soap(
            "<s:Fault><faultcode>s:Client</faultcode><faultstring>UPnPError</faultstring><detail>" +
                "<UPnPError xmlns=\"urn:schemas-upnp-org:control-1-0\"><errorCode>$code</errorCode><errorDescription>" +
                when (code) {
                    401 -> "Invalid Action"
                    402 -> "Invalid Args"
                    701 -> "Transition not available"
                    702, 718 -> "Invalid InstanceID"
                    706 -> "Invalid connection reference"
                    710 -> "Seek mode not supported"
                    711 -> "Illegal seek target"
                    712 -> "Play mode not supported"
                    716 -> "Resource not found"
                    717 -> "Play speed not supported"
                    else -> "Action Failed"
                } + "</errorDescription></UPnPError></detail></s:Fault>",
        ),
    )

private fun parseXml(xml: String): Element {
    requireProtocol(
        xml.length <= 262144 &&
            !xml.contains("<!DOCTYPE", ignoreCase = true) &&
            !xml.contains("<!ENTITY", ignoreCase = true),
    )
    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isExpandEntityReferences = false
    }
    return factory
        .newDocumentBuilder()
        .apply {
            setEntityResolver { _, _ -> throw ProtocolFault(402) }
            setErrorHandler(object : DefaultHandler() {
                override fun error(e: SAXParseException): Nothing = throw e

                override fun fatalError(e: SAXParseException): Nothing = throw e
            })
        }.parse(InputSource(StringReader(xml)))
        .documentElement
}

private fun Element.children(): List<Element> =
    (0 until childNodes.length).mapNotNull {
        childNodes.item(it) as? Element
    }

private fun media(
    uri: String,
    metadata: String,
): RendererMedia =
    runCatching {
        val root = parseXml(metadata)
        val item = root.getElementsByTagNameNS("*", "item").item(0) as? Element ?: root

        fun value(
            namespace: String,
            tag: String,
        ): String? =
            item
                .getElementsByTagNameNS(namespace, tag)
                .item(0)
                ?.textContent
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        val resource = item.getElementsByTagNameNS("*", "res").let { nodes ->
            (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }.let { resources ->
                resources.firstOrNull { it.textContent.trim() == uri } ?: resources.firstOrNull()
            }
        }
        RendererMedia(
            uri = uri,
            title = value("http://purl.org/dc/elements/1.1/", "title") ?: "",
            artist = value("urn:schemas-upnp-org:metadata-1-0/upnp/", "artist")
                ?: value("http://purl.org/dc/elements/1.1/", "creator"),
            album = value("urn:schemas-upnp-org:metadata-1-0/upnp/", "album"),
            artworkUri = value("urn:schemas-upnp-org:metadata-1-0/upnp/", "albumArtURI")?.takeIf(::httpUri),
            durationMs = resource?.getAttribute("duration")?.let(::parseTime),
        )
    }.getOrDefault(RendererMedia(uri, ""))

private fun httpUri(value: String): Boolean =
    runCatching {
        URI(value).let {
            it.scheme?.lowercase() in setOf("http", "https") && !it.host.isNullOrEmpty() && it.rawUserInfo == null
        }
    }.getOrDefault(false)

private fun parseTime(value: String): Long? =
    Regex("([0-9]{1,7}):([0-5][0-9]):([0-5][0-9])(?:\\.([0-9]{1,3}))?")
        .matchEntire(value)
        ?.destructured
        ?.let { (hours, minutes, seconds, fraction) ->
            hours.toLong() * 3600000 + minutes.toLong() * 60000 + seconds.toLong() * 1000 +
                fraction.padEnd(3, '0').toLong()
        }

private fun time(milliseconds: Long): String =
    (milliseconds.coerceAtLeast(0) / 1000).let { seconds ->
        "${seconds / 3600}:${(seconds / 60 % 60).toString().padStart(2, '0')}:" +
            "${(seconds % 60).toString().padStart(2, '0')}"
    }

private fun trackCount(state: RendererState): String = if (state.uri.isEmpty()) "0" else "1"

private fun transportActions(state: RendererState): String =
    when {
        state.uri.isEmpty() -> ""
        state.transportState == "PLAYING" -> "Pause,Stop,Seek,Next,Previous"
        else -> "Play,Stop,Seek,Next,Previous"
    }

private fun String.escapeXml(): String =
    replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

private fun fields(values: List<Pair<String, String>>): String =
    values.joinToString("") { (name, value) ->
        "<$name>${value.escapeXml()}</$name>"
    }

private fun soap(content: String): String =
    XML_HEADER +
        "<s:Envelope xmlns:s=\"$SOAP_NAMESPACE\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">" +
        "<s:Body>$content</s:Body></s:Envelope>"

private fun propertySet(vararg values: Pair<String, String>): String =
    XML_HEADER +
        "<e:propertyset xmlns:e=\"urn:schemas-upnp-org:event-1-0\">" +
        values.joinToString("") {
            "<e:property>${fields(listOf(it))}</e:property>"
        } + "</e:propertyset>"

private fun lastChange(
    service: String,
    values: List<Pair<String, String>>,
): String =
    "<Event xmlns=\"urn:schemas-upnp-org:metadata-1-0/$service/\"><InstanceID val=\"0\">" +
        values.joinToString("") { (name, value) ->
            "<$name val=\"${value.escapeXml()}\"/>"
        } + "</InstanceID></Event>"

/** Send the same track details to a controller when playback was started on the dashboard. */
internal fun RendererMedia.asDidl(): String =
    buildString {
        append("""<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" """)
        append("""xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">""")
        append("""<item id="1" parentID="0" restricted="1">""")
        append("<dc:title>${title.escapeXml()}</dc:title>")
        append("<upnp:class>object.item.audioItem.musicTrack</upnp:class>")
        artist?.let { append("<upnp:artist>${it.escapeXml()}</upnp:artist>") }
        album?.let { append("<upnp:album>${it.escapeXml()}</upnp:album>") }
        artworkUri?.let { append("<upnp:albumArtURI>${it.escapeXml()}</upnp:albumArtURI>") }
        append("""<res protocolInfo="http-get:*:*:*">${uri.escapeXml()}</res></item></DIDL-Lite>""")
    }
