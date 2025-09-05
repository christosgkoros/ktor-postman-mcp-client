package com.postman.mcp

import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.logging.*
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.websocket.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.slf4j.LoggerFactory
import java.util.concurrent.atomic.AtomicLong

class McpClient(private val serverUrl: String) {
    private val logger = LoggerFactory.getLogger(McpClient::class.java)
    private val client = HttpClient(CIO) {
        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                prettyPrint = true
            })
        }
        install(Logging) {
            level = LogLevel.INFO
        }
        install(WebSockets)
    }
    
    private val requestIdCounter = AtomicLong(0)
    private val responseChannel = Channel<McpResponse>(Channel.UNLIMITED)
    private var session: DefaultClientWebSocketSession? = null
    private var isInitialized = false
    private var serverCapabilities: ServerCapabilities? = null
    
    suspend fun connect(): Boolean {
        return try {
            logger.info("Connecting to MCP server at: $serverUrl")
            
            session = client.webSocketSession {
                url(serverUrl)
                header("Sec-WebSocket-Protocol", "mcp")
            }
            
            session?.let { ws ->
                // Start listening for responses
                CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
                    try {
                        for (frame in ws.incoming) {
                            if (frame is Frame.Text) {
                                val text = frame.readText()
                                logger.debug("Received: $text")
                                try {
                                    val response = Json.decodeFromString<McpResponse>(text)
                                    responseChannel.send(response)
                                } catch (e: Exception) {
                                    logger.error("Failed to parse response: $text", e)
                                }
                            }
                        }
                    } catch (e: Exception) {
                        logger.error("Error in message listener", e)
                    }
                }
                
                // Initialize the connection
                initialize()
            }
            
            true
        } catch (e: Exception) {
            logger.error("Failed to connect to MCP server", e)
            false
        }
    }
    
    private suspend fun initialize() {
        val initParams = InitializeParams(
            capabilities = ClientCapabilities(
                roots = RootsCapability(listChanged = false),
                sampling = SamplingCapability(enabled = false)
            ),
            clientInfo = ClientInfo(
                name = "Ktor MCP Client",
                version = "1.0.0"
            )
        )
        
        val response = sendRequest("initialize", Json.encodeToJsonElement(initParams))
        response?.let {
            if (it.error == null) {
                try {
                    val result = Json.decodeFromJsonElement<InitializeResult>(it.result!!)
                    serverCapabilities = result.capabilities
                    isInitialized = true
                    logger.info("Successfully initialized MCP connection with server: ${result.serverInfo.name} v${result.serverInfo.version}")
                    
                    // Send initialized notification
                    sendNotification("notifications/initialized")
                } catch (e: Exception) {
                    logger.error("Failed to parse initialize result", e)
                }
            } else {
                logger.error("Initialize failed: ${it.error}")
            }
        }
    }
    
    suspend fun listTools(): List<Tool> {
        if (!isInitialized) {
            logger.warn("Client not initialized")
            return emptyList()
        }
        
        val response = sendRequest("tools/list", null)
        return response?.let {
            if (it.error == null && it.result != null) {
                try {
                    val toolsObject = it.result.jsonObject
                    val toolsArray = toolsObject["tools"]?.jsonArray ?: JsonArray(emptyList())
                    toolsArray.map { toolElement ->
                        Json.decodeFromJsonElement<Tool>(toolElement)
                    }
                } catch (e: Exception) {
                    logger.error("Failed to parse tools list", e)
                    emptyList()
                }
            } else {
                logger.error("List tools failed: ${it.error}")
                emptyList()
            }
        } ?: emptyList()
    }
    
    suspend fun callTool(toolName: String, arguments: JsonElement? = null): CallToolResult? {
        if (!isInitialized) {
            logger.warn("Client not initialized")
            return null
        }
        
        val params = CallToolParams(name = toolName, arguments = arguments)
        val response = sendRequest("tools/call", Json.encodeToJsonElement(params))
        
        return response?.let {
            if (it.error == null && it.result != null) {
                try {
                    Json.decodeFromJsonElement<CallToolResult>(it.result)
                } catch (e: Exception) {
                    logger.error("Failed to parse tool call result", e)
                    null
                }
            } else {
                logger.error("Tool call failed: ${it.error}")
                null
            }
        }
    }
    
    private suspend fun sendRequest(method: String, params: JsonElement?): McpResponse? {
        val requestId = requestIdCounter.incrementAndGet().toString()
        val request = McpRequest(
            id = requestId,
            method = method,
            params = params
        )
        
        try {
            val message = Json.encodeToString(request)
            logger.debug("Sending: $message")
            session?.send(Frame.Text(message))
            
            // Wait for response with matching ID
            while (true) {
                val response = responseChannel.receive()
                if (response.id == requestId) {
                    return response
                }
                // Put back non-matching responses (shouldn't happen in this simple implementation)
                responseChannel.send(response)
            }
        } catch (e: Exception) {
            logger.error("Failed to send request", e)
            return null
        }
    }
    
    private suspend fun sendNotification(method: String, params: JsonElement? = null) {
        val notification = buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", method)
            params?.let { put("params", it) }
        }
        
        try {
            val message = Json.encodeToString(notification)
            logger.debug("Sending notification: $message")
            session?.send(Frame.Text(message))
        } catch (e: Exception) {
            logger.error("Failed to send notification", e)
        }
    }
    
    suspend fun disconnect() {
        try {
            session?.close()
            client.close()
            logger.info("Disconnected from MCP server")
        } catch (e: Exception) {
            logger.error("Error during disconnect", e)
        }
    }
}
