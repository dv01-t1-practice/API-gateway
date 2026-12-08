# DV01 API gateway

Single entry point of the frontend. It checks the session and proxies requests to the services, like Spring Cloud
Gateway: routes are configured in `application.yaml`, there is no code per endpoint.

## Routing

A request is handled by the first route of `gateway.routes` matching its path and method:

```yaml
- id: risk-service
  service: risk-service                     # a name from gateway.services
  paths: [/api/v1/scenario/**, /api/v1/calculator/**]
  methods: [GET, POST]                      # optional: every method by default
  rewrite-path: /api/v1/other               # optional: the request path is kept by default
  authenticated: true                       # default
```

- `/a/b/**` matches `/a/b` and every path under it; `/a/b` matches only itself.
- The request path, the query string, the body and headers are sent to the service as they are, so a new endpoint
  under a routed path needs no change of the gateway.
- `authenticated: true` requires the `session` cookie of the auth service. The gateway finds its user in Redis and sends
  the user ID in `X-User-Id`. The auth service (`gateway.session.service`) also gets the session ID in `X-Session-Id`,
  to end the session on logout; other services do not need this credential.
- `X-User-Id`, `X-Session-Id` and `Cookie` of clients are never sent to services: services trust these headers.

Every error is JSON `{"message": "...", "probableSolution": "..."}`. JSON errors of services are sent as they are;
an error of a service without a JSON body (an HTML page of Quarkus, an empty body) is replaced with this JSON and keeps
the status of the service. Errors of the gateway itself:

| Status | When |
|---|---|
| 401 | No session cookie, or the session has expired |
| 404 | No route for the path and the method, inside or outside `/api/v1` |
| 405 | A path outside `/api/v1` is routed only for other methods |
| 502 | The service is unavailable |
| 503 | Redis with sessions is unavailable |
| 504 | The service has sent nothing for `gateway.response-timeout` |

## Routes

| Gateway path | Service |
|---|---|
| `POST /api/v1/auth/registration`, `POST /api/v1/auth/login` (public) | auth: `POST /user`, `POST /auth` |
| `/api/v1/auth/me`, `/email`, `/password`, `/send-email-code`, `/verify` | auth: `/user`, `/user/email`, `/user/password`, `/verification/*` |
| `/api/v1/user/**`, `/api/v1/verification/**`, `POST /api/v1/auth`, `POST /api/v1/auth/logout` | auth, as they are |
| `/api/v1/scenario/**`, `/hypothetical-trade/**`, `/calculator/**`, `/risk-metric/**` | risk, as they are |
| `POST /api/v1/calculator/hypotheticalTrade` | risk: `POST /calculator/hypothetical-trade` |
| `/api/v1/snapshot/**` | parsing, as they are |
| `GET /api/v1/docs/{service}` (public) | OpenAPI document of the service, shown in `/q/swagger-ui` |
| `GET /api/v1/health` | the gateway itself |

## Configuration

| Variable | Default |
|---|---|
| `AUTH_SERVICE_URL` | `http://localhost:8081` |
| `RISK_SERVICE_URL` | `http://localhost:8082` |
| `PARSING_SERVICE_URL` | `http://localhost:8083` |
| `REDIS_URL`, `REDIS_PASSWORD` | `redis://redis:6379`, `secret`: the Redis of the auth service |
| `CORS_ORIGINS` | localhost with any port |

Only scheme, host and port of a service URL are used, so values ending with `/api/v1` work too.
