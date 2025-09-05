package com.postman

import com.postman.mcp.HttpMcpClient
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.json.*

fun main() {
    embeddedServer(Netty, port = 8080, host = "0.0.0.0", module = Application::module)
        .start(wait = true)
}

fun Application.module() {
    configureSerialization()
    configureCORS()
    configureRouting()
}

fun Application.configureSerialization() {
    install(ContentNegotiation) {
        json(Json {
            ignoreUnknownKeys = true
            prettyPrint = true
        })
    }
}

fun Application.configureCORS() {
    install(CORS) {
        allowMethod(HttpMethod.Options)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Delete)
        allowMethod(HttpMethod.Patch)
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HttpHeaders.ContentType)
        anyHost()
    }
}


fun Application.configureRouting() {
    // Initialize MCP client
    val mcpClient = HttpMcpClient("https://mcp.postman.com/mcp")
    
    routing {
        get("/") {
            call.respondText(
                """
                <!DOCTYPE html>
                <html>
                <head>
                    <title>Ktor MCP Client</title>
                    <style>
                        body { font-family: Arial, sans-serif; margin: 40px; background: #f5f5f5; }
                        .container { max-width: 800px; margin: 0 auto; background: white; padding: 30px; border-radius: 8px; box-shadow: 0 2px 10px rgba(0,0,0,0.1); }
                        h1 { color: #333; border-bottom: 2px solid #007acc; padding-bottom: 10px; }
                        .endpoint { background: #f8f9fa; padding: 15px; margin: 10px 0; border-radius: 5px; border-left: 4px solid #007acc; }
                        .method { font-weight: bold; color: #007acc; }
                        .path { font-family: monospace; background: #e9ecef; padding: 2px 6px; border-radius: 3px; }
                        .description { margin-top: 8px; color: #666; }
                        .status { padding: 10px; margin: 10px 0; border-radius: 5px; }
                        .success { background: #d4edda; border: 1px solid #c3e6cb; color: #155724; }
                        .error { background: #f8d7da; border: 1px solid #f5c6cb; color: #721c24; }
                    </style>
                </head>
                <body>
                    <div class="container">
                        <h1>🚀 Ktor MCP Client</h1>
                        <p>This application connects to the Postman MCP server and provides REST endpoints to interact with it.</p>
                        
                        <h2>Available Endpoints:</h2>
                        
                        <div class="endpoint">
                            <div><span class="method">POST</span> <span class="path">/mcp/connect</span></div>
                            <div class="description">Connect to the Postman MCP server</div>
                        </div>
                        
                        <div class="endpoint">
                            <div><span class="method">GET</span> <span class="path">/mcp/tools</span></div>
                            <div class="description">List all available tools from the MCP server</div>
                        </div>
                        
                        <div class="endpoint">
                            <div><span class="method">POST</span> <span class="path">/mcp/tools/call</span></div>
                            <div class="description">Call a specific tool with parameters</div>
                            <div class="description">Body: <code>{"toolName": "tool_name", "arguments": {...}}</code></div>
                        </div>
                        
                        <div class="endpoint">
                            <div><span class="method">POST</span> <span class="path">/mcp/disconnect</span></div>
                            <div class="description">Disconnect from the MCP server</div>
                        </div>
                        
                        <h2>Quick Start:</h2>
                        <ol>
                            <li>First, connect to the MCP server: <code>POST /mcp/connect</code></li>
                            <li>List available tools: <code>GET /mcp/tools</code></li>
                            <li>Call a tool: <code>POST /mcp/tools/call</code></li>
                        </ol>
                    </div>
                </body>
                </html>
                """.trimIndent(),
                ContentType.Text.Html
            )
        }
        
        post("/mcp/connect") {
            try {
                val connected = mcpClient.connect()
                if (connected) {
                    call.respond(HttpStatusCode.OK, mapOf(
                        "status" to "success",
                        "message" to "Successfully connected to Postman MCP server"
                    ))
                } else {
                    call.respond(HttpStatusCode.ServiceUnavailable, mapOf(
                        "status" to "error",
                        "message" to "Failed to connect to MCP server"
                    ))
                }
            } catch (e: Exception) {
                call.respond(HttpStatusCode.InternalServerError, mapOf(
                    "status" to "error",
                    "message" to "Connection error: ${e.message}"
                ))
            }
        }
        
        get("/mcp/tools") {
            try {
                val tools = mcpClient.listTools()
                call.respond(HttpStatusCode.OK, mapOf(
                    "status" to "success",
                    "tools" to tools
                ))
            } catch (e: Exception) {
                call.respond(HttpStatusCode.InternalServerError, mapOf(
                    "status" to "error",
                    "message" to "Failed to list tools: ${e.message}"
                ))
            }
        }
        
        get("/mcp/tools/raw") {
            try {
                val rawResponse = mcpClient.getRawToolsResponse()
                if (rawResponse != null) {
                    call.respondText(rawResponse, ContentType.Application.Json)
                } else {
                    call.respond(HttpStatusCode.InternalServerError, mapOf(
                        "status" to "error",
                        "message" to "Failed to get raw tools response - client may not be initialized"
                    ))
                }
            } catch (e: Exception) {
                call.respond(HttpStatusCode.InternalServerError, mapOf(
                    "status" to "error",
                    "message" to "Failed to get raw tools response: ${e.message}"
                ))
            }
        }
        
        post("/mcp/tools/test") {
            try {
                val requestBody = call.receiveText()
                val jsonBody = Json.parseToJsonElement(requestBody).jsonObject
                
                val toolName = jsonBody["toolName"]?.jsonPrimitive?.content ?: "get_collections"
                val arguments = jsonBody["arguments"] ?: JsonObject(emptyMap())
                
                // Try to call a simple tool
                val result = mcpClient.callTool(toolName, arguments)
                if (result != null) {
                    call.respond(HttpStatusCode.OK, mapOf(
                        "status" to "success",
                        "result" to result
                    ))
                } else {
                    call.respond(HttpStatusCode.BadRequest, mapOf(
                        "status" to "error",
                        "message" to "Tool call failed or returned null"
                    ))
                }
            } catch (e: Exception) {
                call.respond(HttpStatusCode.InternalServerError, mapOf(
                    "status" to "error",
                    "message" to "Tool call error: ${e.message}"
                ))
            }
        }
        
        get("/mcp/debug") {
            try {
                // Create a simple test request to see what we're sending
                val testRequest = buildJsonObject {
                    put("jsonrpc", "2.0")
                    put("id", "test-123")
                    put("method", "tools/list")
                }
                
                call.respond(HttpStatusCode.OK, mapOf(
                    "status" to "debug",
                    "testRequest" to testRequest,
                    "message" to "This is what we would send to the MCP server"
                ))
            } catch (e: Exception) {
                call.respond(HttpStatusCode.InternalServerError, mapOf(
                    "status" to "error",
                    "message" to "Debug error: ${e.message}"
                ))
            }
        }
        
        get("/mcp/debug/tool") {
            try {
                // Test calling getWorkspaces directly with detailed logging
                println("=== DEBUG: Starting getWorkspaces call ===")
                val result = mcpClient.callTool("getWorkspaces", JsonObject(emptyMap()))
                println("=== DEBUG: Result received: $result ===")
                
                call.respond(HttpStatusCode.OK, mapOf(
                    "status" to "debug",
                    "result" to if (result != null) Json.encodeToString(JsonElement.serializer(), result) else null,
                    "message" to "Direct tool call result - check server logs for details"
                ))
            } catch (e: Exception) {
                println("=== DEBUG: Exception occurred: ${e.message} ===")
                e.printStackTrace()
                call.respond(HttpStatusCode.InternalServerError, mapOf(
                    "status" to "error",
                    "message" to "Debug tool call error: ${e.message}"
                ))
            }
        }
        
        
        post("/mcp/tools/call") {
            try {
                val requestBody = call.receiveText()
                val jsonBody = Json.parseToJsonElement(requestBody).jsonObject
                
                val toolName = jsonBody["toolName"]?.jsonPrimitive?.content
                    ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf(
                        "status" to "error",
                        "message" to "Missing 'toolName' parameter"
                    ))
                
                val arguments = jsonBody["arguments"]
                
                val result = mcpClient.callTool(toolName, arguments)
                if (result != null) {
                    call.respond(HttpStatusCode.OK, mapOf(
                        "status" to "success",
                        "result" to Json.encodeToString(JsonElement.serializer(), result)
                    ))
                } else {
                    call.respond(HttpStatusCode.BadRequest, mapOf(
                        "status" to "error",
                        "message" to "Tool call failed"
                    ))
                }
            } catch (e: Exception) {
                call.respond(HttpStatusCode.InternalServerError, mapOf(
                    "status" to "error",
                    "message" to "Tool call error: ${e.message}"
                ))
            }
        }
        
        post("/mcp/disconnect") {
            try {
                mcpClient.disconnect()
                call.respond(HttpStatusCode.OK, mapOf(
                    "status" to "success",
                    "message" to "Disconnected from MCP server"
                ))
            } catch (e: Exception) {
                call.respond(HttpStatusCode.InternalServerError, mapOf(
                    "status" to "error",
                    "message" to "Disconnect error: ${e.message}"
                ))
            }
        }
        
        // Health check endpoint
        get("/health") {
            call.respond(HttpStatusCode.OK, mapOf(
                "status" to "healthy",
                "service" to "Ktor MCP Client",
                "version" to "1.0.0"
            ))
        }
    }
}
