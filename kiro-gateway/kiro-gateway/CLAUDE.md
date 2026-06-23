# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Commands

### Setup
```bash
pip install -r requirements.txt
cp .env.example .env
# Edit .env with your credentials
```

### Running
```bash
# Start the server (default: localhost:8000)
python main.py

# Custom port
python main.py --port 9000

# Custom host and port
python main.py --host 127.0.0.1 --port 9000

# Using uvicorn directly
uvicorn main:app --host 0.0.0.0 --port 8000
```

### Testing
```bash
# Run all tests
pytest

# Run unit tests only
pytest tests/unit

# Run integration tests only
pytest tests/integration

# Run specific test file
pytest tests/unit/test_auth.py

# Run specific test function
pytest tests/unit/test_auth.py::test_token_refresh

# Run with verbose output
pytest -v

# Run with coverage
pytest --cov=kiro tests/

# Manual API testing (real API calls, not automated tests)
python manual_api_test.py
```

### Linting & Code Quality
No built-in linting is configured. The project follows standard Python conventions.

## Architecture

### Project Structure

**Core entry point:**
- `main.py` — FastAPI application setup, middleware configuration, route registration

**Package: `/kiro/` — Main gateway logic**
- `config.py` — Centralized environment variable handling and constants
- `auth.py` — Token lifecycle management (Kiro Desktop Auth + AWS SSO OIDC support)
- `account_manager.py` — Multi-account support with automatic failover
- `model_resolver.py` — Model name normalization and alias resolution
- `cache.py` — Model info caching
- `http_client.py` — HTTP client with proxy/VPN and retry logic

**API Routes:**
- `routes_openai.py` — `/v1/chat/completions` (OpenAI-compatible endpoint)
- `routes_anthropic.py` — `/v1/messages` (Anthropic-compatible endpoint)

**Request/Response Conversion:**
- `converters_core.py` — Shared conversion logic
- `converters_anthropic.py` — OpenAI → Anthropic request conversion
- `models_openai.py`, `models_anthropic.py` — Pydantic models for validation
- `payload_guards.py` — Request validation and guards

**Streaming:**
- `streaming_core.py` — Base streaming logic
- `streaming_openai.py` — OpenAI format SSE streaming

**Error Handling:**
- `kiro_errors.py` — Kiro API error parsing
- `network_errors.py` — Network-level error handling
- `account_errors.py` — Account system errors

**Other:**
- `debug_middleware.py` — Optional debug logging middleware
- `parsers.py` — Response parsing utilities
- `exceptions.py` — FastAPI exception handlers

**Configuration Files:**
- `.env.example` — Example environment variables
- `credentials.json.example` — Example multi-account setup
- `requirements.txt` — Python dependencies

**Testing:**
- `tests/unit/` — Unit tests (isolated components)
- `tests/integration/` — Integration tests (real API, requires valid credentials)
- `tests/conftest.py` — Shared fixtures and mocks
- `manual_api_test.py` — Script for manual testing with live API

### High-Level Request Flow

1. **Client Request** → `routes_openai.py` or `routes_anthropic.py`
2. **Authentication** → `auth.py` (automatic token refresh if needed)
3. **Model Resolution** → `model_resolver.py` (normalize model name, check alias)
4. **Account Selection** (if enabled) → `account_manager.py` (select active account or failover)
5. **Request Conversion** → `converters_anthropic.py` (OpenAI → Anthropic if needed)
6. **Kiro API Call** → `http_client.py` (proxy/VPN support, retry logic)
7. **Response Streaming** → `streaming_openai.py` (SSE format)
8. **Error Handling** → `kiro_errors.py` + `exceptions.py` (transform Kiro errors to API format)

### Key Design Patterns

**Configuration Management** (`config.py`)
- Centralized environment variable loading with `_get_raw_env_value()` for Windows path handling
- Constants and derived values (e.g., `get_kiro_api_host()`, `get_kiro_q_host()`)
- Supports three credential sources: `.env`, JSON file, or AWS SSO SQLite database

**Authentication** (`auth.py`, `account_manager.py`)
- Detects auth type automatically: Kiro Desktop Auth vs. AWS SSO OIDC (kiro-cli)
- Thread-safe token refresh with `asyncio.Lock` to prevent concurrent refresh
- Account failover: when one account hits rate limit (429) or quota (402), automatically tries next account

**Model Resolution** (`model_resolver.py`)
- Flexible model name matching: accepts `claude-sonnet-4-5`, `claude-sonnet-4.5`, versioned names
- Normalizes to internal format for Kiro API
- Supports model aliases (e.g., `gpt-4` → specific Claude model)

**Request/Response Conversion**
- OpenAI `/v1/chat/completions` ↔ Anthropic `/v1/messages` (format conversion in `converters_anthropic.py`)
- Tool calling, streaming, and system prompt handling
- Anthropic-native `/v1/messages` endpoint passes through without conversion

**Error Handling**
- `kiro_errors.py` parses Kiro API error responses and extracts error details
- `network_errors.py` handles connection issues (DNS, timeout, proxy errors)
- FastAPI exception handlers in `exceptions.py` transform all errors to client-compatible format

**Streaming**
- SSE (Server-Sent Events) streaming for both OpenAI and Anthropic formats
- `streaming_core.py` handles stream event serialization
- Proper handling of stream cancellation and error propagation

### Credentials & Authentication

Three configuration options (in priority order):
1. **`.env` environment variables** — Simple setup for single account
2. **JSON credentials file** — Kiro IDE or AWS SSO credentials (auto-detects auth type)
3. **SQLite database** — kiro-cli database path (auto-reads credentials)

Multi-account system (optional, enable with `ACCOUNT_SYSTEM=true`):
- Reads accounts from `credentials.json` (migrated from `.env` on first startup)
- Supports mixed credential sources (JSON, SQLite, inline tokens)
- Automatic failover when one account hits rate limit

### Testing Strategy

**Unit tests** (`tests/unit/`) — Test isolated components with mocks
- Use `conftest.py` fixtures for common test data and mocks
- Example: `test_auth.py` tests token refresh without making real API calls

**Integration tests** (`tests/integration/`) — Test with real Kiro API
- Requires valid credentials in `.env`
- Tests full request/response cycle
- Read `tests/README.md` for detailed test documentation

**Manual API testing** (`manual_api_test.py`)
- For ad-hoc testing with the live API
- Useful for debugging specific request/response scenarios

## Common Development Tasks

**Adding a new route:**
1. Define Pydantic models in `models_openai.py` or `models_anthropic.py`
2. Create endpoint in `routes_openai.py` or `routes_anthropic.py`
3. Add validation guards if needed in `payload_guards.py`
4. Test with `pytest tests/unit/test_routes_*.py`

**Handling a new error type:**
1. Add error pattern to `kiro_errors.py` error parsing logic
2. Map error to appropriate HTTP status code
3. Add exception handler in `exceptions.py` if needed
4. Write test in `tests/unit/test_errors.py`

**Modifying request/response conversion:**
- OpenAI → Anthropic: edit `converters_anthropic.py`
- Both directions: review `converters_core.py` for shared logic
- Pydantic models: `models_openai.py`, `models_anthropic.py`

**Debugging a streaming issue:**
- Check `streaming_openai.py` for format issues
- Review `streaming_core.py` for event serialization
- Enable debug logging: set `DEBUG_MODE=errors` or `DEBUG_MODE=all` in `.env`
- Debug logs saved to `debug_logs/` folder

**Adding multi-account support:**
- Configuration in `credentials.json` (see `credentials.json.example`)
- Account selection logic in `account_manager.py`
- Failover behavior: rate limits (429) trigger account switch

## Token Management

- Tokens are automatically refreshed before expiration (threshold: 60 seconds, configurable)
- Thread-safe: only one refresh happens concurrently (`asyncio.Lock` in `auth.py`)
- Supports both Kiro Desktop Auth and AWS SSO OIDC refresh endpoints
- Account manager tracks refresh failures and temporarily disables bad accounts

## Debugging

**Enable debug logging:**
```env
DEBUG_MODE=errors  # Log only failed requests (recommended)
# or
DEBUG_MODE=all     # Log every request
```

**Debug output location:** `debug_logs/` folder

**Debug files created per request:**
- `request_body.json` — Client request (OpenAI format)
- `kiro_request_body.json` — Request sent to Kiro API
- `response_stream_raw.txt` — Raw stream from Kiro
- `response_stream_modified.txt` — Transformed stream (client format)
- `app_logs.txt` — Application logs
- `error_info.json` — Error details (on errors only)

## Environment Variables Reference

**Authentication:**
- `REFRESH_TOKEN` — Direct refresh token
- `KIRO_CREDS_FILE` — Path to credentials JSON (Kiro IDE or AWS SSO)
- `KIRO_CLI_DB_FILE` — Path to kiro-cli SQLite database
- `PROFILE_ARN` — AWS profile ARN (optional for AWS SSO)

**Server:**
- `SERVER_HOST` — Bind host (default: 0.0.0.0)
- `SERVER_PORT` — Bind port (default: 8000)
- `PROXY_API_KEY` — API key for accessing this gateway

**Network:**
- `VPN_PROXY_URL` — HTTP/SOCKS5 proxy URL for outbound requests
- `KIRO_API_REGION` — API region (default: us-east-1)

**Features:**
- `ACCOUNT_SYSTEM` — Enable multi-account support (default: false)
- `DEBUG_MODE` — Debug logging: off, errors, all (default: off)

See `.env.example` for complete reference.

## License

AGPL-3.0 — see LICENSE file for details.
