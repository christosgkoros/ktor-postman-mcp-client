package com.postman.mcp

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.logging.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.slf4j.LoggerFactory
import java.util.concurrent.atomic.AtomicLong

class HttpMcpClient(
    private val serverUrl: String,
    private val authToken: String = System.getenv("POSTMAN_API_KEY")
) {
    private val logger = LoggerFactory.getLogger(HttpMcpClient::class.java)
    private val client = HttpClient(CIO) {
        install(ContentNegotiation) {

            json(Json {
                ignoreUnknownKeys = true
                prettyPrint = true
                isLenient = true
                explicitNulls = false
                coerceInputValues = true
            })
        }
        install(Logging) {
            level = LogLevel.INFO
        }
    }
    
    private val requestIdCounter = AtomicLong(0)
    private var isInitialized = false
    private var serverCapabilities: ServerCapabilities? = null
    
    suspend fun connect(): Boolean {
        return try {
            logger.info("Connecting to HTTP MCP server at: $serverUrl")
            
            // Initialize the connection
            initialize()
            true
        } catch (e: Exception) {
            logger.error("Failed to connect to MCP server", e)
            false
        }
    }
    
    private suspend fun initialize() {
        // Create a simple, minimal initialize request
        val initRequest = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", "1")
            put("method", "initialize")
            put("params", buildJsonObject {
                put("protocolVersion", "2024-11-05")
                put("capabilities", buildJsonObject {
                    put("roots", buildJsonObject {
                        put("listChanged", false)
                    })
                    put("sampling", buildJsonObject {
                        put("enabled", false)
                    })
                })
                put("clientInfo", buildJsonObject {
                    put("name", "Ktor HTTP MCP Client")
                    put("version", "1.0.0")
                })
            })
        }
        
        try {
            val message = Json.encodeToString(initRequest)
            logger.debug("Sending initialize request: $message")
            
            val response = client.post(serverUrl) {
                contentType(ContentType.Application.Json)
                header("Authorization", "Bearer $authToken")
                header("Accept", "application/json, text/event-stream")
                setBody(message)
            }
            
            val responseBody = response.body<String>()
            logger.debug("Initialize response: $responseBody")
            
            // For now, just mark as initialized if we get any response
            if (response.status.value < 500) {
                isInitialized = true
                logger.info("MCP client marked as initialized (simplified)")
                
                // Send initialized notification
                sendNotification("notifications/initialized")
            }
        } catch (e: Exception) {
            logger.error("Initialize failed", e)
        }
    }
    
    suspend fun getRawToolsResponse(): String? {
        if (!isInitialized) {
            logger.warn("Client not initialized")
            return null
        }
        
        // Create a simple tools/list request
        val toolsRequest = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", requestIdCounter.incrementAndGet().toString())
            put("method", "tools/list")
        }
        
        return try {
            val message = Json.encodeToString(toolsRequest)
            logger.debug("Sending tools request: $message")
            
            val response = client.post(serverUrl) {
                contentType(ContentType.Application.Json)
                header("Authorization", "Bearer $authToken")
                header("Accept", "application/json, text/event-stream")
                setBody(message)
            }
            
            val responseBody = response.body<String>()
            logger.debug("Tools response: $responseBody")
            responseBody
        } catch (e: Exception) {
            logger.error("Failed to get tools", e)
            null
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
                    logger.debug("Raw tools response: ${it.result}")
                    
                    // Handle different response formats
                    val toolsArray = when {
                        it.result.jsonObject.containsKey("tools") -> {
                            it.result.jsonObject["tools"]?.jsonArray ?: JsonArray(emptyList())
                        }
                        it.result is JsonArray -> {
                            it.result.jsonArray
                        }
                        else -> {
                            logger.warn("Unexpected tools response format: ${it.result}")
                            JsonArray(emptyList())
                        }
                    }
                    
                    toolsArray.mapNotNull { toolElement ->
                        try {
                            Json.decodeFromJsonElement<Tool>(toolElement)
                        } catch (e: Exception) {
                            logger.warn("Failed to parse individual tool: $toolElement", e)
                            null
                        }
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
    
    suspend fun callTool(toolName: String, arguments: JsonElement? = null): JsonElement? {
        if (!isInitialized) {
            logger.warn("Client not initialized")
            return null
        }
        
        // Create a simple tools/call request
        val toolCallRequest = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", requestIdCounter.incrementAndGet().toString())
            put("method", "tools/call")
            put("params", buildJsonObject {
                put("name", toolName)
                if (arguments != null) {
                    put("arguments", arguments)
                } else {
                    put("arguments", buildJsonObject { })
                }
            })
        }
        
        return try {
            val message = Json.encodeToString(toolCallRequest)
            println("=== TOOL CALL REQUEST: $message ===")
            
            val response = client.post(serverUrl) {
                contentType(ContentType.Application.Json)
                header("Authorization", "Bearer $authToken")
                header("Accept", "application/json, text/event-stream")
                setBody(message)
            }
            
            val responseBody = response.body<String>()
            println("=== TOOL CALL RESPONSE STATUS: ${response.status} ===")
            println("=== TOOL CALL RESPONSE BODY: $responseBody ===")
            
            // Try to parse as MCP response
            val mcpResponse = Json.decodeFromString<McpResponse>(responseBody)
            
            if (mcpResponse.error == null && mcpResponse.result != null) {
                println("=== Tool call successful ===")
                mcpResponse.result
            } else {
                println("=== Tool call failed: ${mcpResponse.error} ===")
                null
            }
        } catch (e: Exception) {
            println("=== Failed to call tool: ${e.message} ===")
            e.printStackTrace()
            null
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
            logger.debug("Sending HTTP request: $message")
            
            val response = client.post(serverUrl) {
                contentType(ContentType.Application.Json)
                header("Authorization", "Bearer $authToken")
                header("Accept", "application/json, text/event-stream")
                setBody(message)
            }
            
            val responseBody = response.body<String>()
            logger.debug("Received HTTP response: $responseBody")
            
            return try {
                Json.decodeFromString<McpResponse>(responseBody)
            } catch (e: Exception) {
                logger.error("Failed to parse response as McpResponse: $responseBody", e)
                // Try to parse as a generic JSON and create a response
                val jsonElement = Json.parseToJsonElement(responseBody)
                McpResponse(
                    jsonrpc = "2.0",
                    id = requestId,
                    result = jsonElement,
                    error = null
                )
            }
        } catch (e: Exception) {
            logger.error("Failed to send HTTP request", e)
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
            logger.debug("Sending HTTP notification: $message")
            
            client.post(serverUrl) {
                contentType(ContentType.Application.Json)
                header("Authorization", "Bearer $authToken")
                header("Accept", "application/json, text/event-stream")
                setBody(message)
            }
        } catch (e: Exception) {
            logger.error("Failed to send HTTP notification", e)
        }
    }
    
    suspend fun disconnect() {
        try {
            client.close()
            logger.info("Disconnected from HTTP MCP server")
        } catch (e: Exception) {
            logger.error("Error during disconnect", e)
        }
    }
}