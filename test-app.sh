#!/bin/bash

echo "🚀 Testing Ktor MCP Client Application"
echo "======================================"

# Wait a moment for the server to start
sleep 3

echo "1. Testing health endpoint..."
curl -s http://localhost:8080/health | jq . || echo "Health check failed"

echo -e "\n2. Testing MCP connection..."
curl -s -X POST http://localhost:8080/mcp/connect | jq . || echo "MCP connection failed"

echo -e "\n3. Testing tools listing..."
curl -s http://localhost:8080/mcp/tools | jq . || echo "Tools listing failed"

echo -e "\n4. Testing home page..."
curl -s -I http://localhost:8080/ | head -1

echo -e "\n✅ Test completed!"
echo "Visit http://localhost:8080 in your browser to see the web interface"
