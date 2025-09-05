# Ktor MCP Client

A Ktor application that connects to the Postman MCP (Model Context Protocol) server and provides REST endpoints to interact with it.

## Features

- 🔌 HTTP connection to Postman MCP server at `https://mcp.postman.com/mcp`
- 🛠️ REST API endpoints to interact with MCP tools
- 📋 List available tools from the MCP server
- 🚀 Call MCP tools with parameters
- 🎨 Beautiful web interface for easy interaction
- 📊 Comprehensive logging and error handling

## Quick Start

### Prerequisites

- Java 17 or higher
- Gradle

### Running the Application

1. Clone the repository:
```bash
git clone <repository-url>
cd ktor-client
```

2. Run the application:
```bash
./gradlew run
```

3. Open your browser and navigate to `http://localhost:8080`

## API Endpoints

### 🏠 Home Page
- **GET** `/` - Web interface with API documentation

### 🔌 Connection Management
- **POST** `/mcp/connect` - Connect to the Postman MCP server
- **POST** `/mcp/disconnect` - Disconnect from the MCP server

### 🛠️ Tool Interaction
- **GET** `/mcp/tools` - List all available tools from the MCP server
- **POST** `/mcp/tools/call` - Call a specific tool with parameters

### 💊 Health Check
- **GET** `/health` - Application health status

## Usage Examples

### 1. Connect to MCP Server
```bash
curl -X POST http://localhost:8080/mcp/connect
```

### 2. List Available Tools
```bash
curl http://localhost:8080/mcp/tools
```

### 3. Call a Tool
```bash
curl -X POST http://localhost:8080/mcp/tools/call \
  -H "Content-Type: application/json" \
  -d '{
    "toolName": "example_tool",
    "arguments": {
      "param1": "value1",
      "param2": "value2"
    }
  }'
```

## Architecture

The application consists of several key components:

- **McpClient**: WebSocket client that handles MCP protocol communication
- **McpModels**: Data models for MCP protocol messages
- **Application**: Main Ktor application with REST endpoints
- **Routing**: HTTP routes for API endpoints

## MCP Protocol Support

This client implements the MCP (Model Context Protocol) specification and supports:

- ✅ HTTP transport with authentication
- ✅ Initialize handshake
- ✅ Tool listing
- ✅ Tool calling
- ✅ Error handling
- ✅ JSON-RPC 2.0 messaging

## Configuration

The application runs on:
- **Host**: `0.0.0.0`
- **Port**: `8080`
- **MCP Server**: `https://mcp.postman.com/mcp`

## Development

### Project Structure
```
src/
├── main/
│   ├── kotlin/
│   │   └── com/postman/
│   │       ├── Application.kt          # Main Ktor application
│   │       └── mcp/
│   │           ├── McpClient.kt        # MCP WebSocket client
│   │           └── McpModels.kt        # MCP data models
│   └── resources/
│       └── logback.xml                 # Logging configuration
```

### Building
```bash
./gradlew build
```

### Running Tests
```bash
./gradlew test
```

## Troubleshooting

### Connection Issues
- Ensure you have internet connectivity
- Check if the MCP server at `mcp.postman.com/minimal` is accessible
- Review application logs for detailed error messages

### Port Conflicts
- If port 8080 is in use, modify the port in `Application.kt`
- Or set the `PORT` environment variable

## Contributing

1. Fork the repository
2. Create a feature branch
3. Make your changes
4. Add tests if applicable
5. Submit a pull request

## License

This project is licensed under the MIT License.
