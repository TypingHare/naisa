# Issue API Key

`POST /v1/clients`

Issues a unique API key that can be used to authenticate requests to other API
endpoints. The server registers this endpoint at startup when
`api.issue-keys.on=true`.

## Request

This endpoint does not require any parameters or a request body.

```text
POST /v1/clients
```

## Response

HTTP 201 Created:

```json
{
    "data": { "apiKey": "e98c432a-5a22-4349-a682-e388f7bb7ce1", "id": 102 },
    "message": "API key has been issued."
}
```

Every issued API key is guaranteed to be unique within the database. Clients
must include the issued API key in the `Authorization` header when making
requests to other API endpoints that require authentication.

## Call-order constraints

1. No prior call or `Authorization` header is required. This endpoint is only
   registered when `api.issue-keys.on=true`.
2. Call this endpoint before calling any authenticated endpoint unless you
   already hold an API key supplied by the database operator.
3. The returned `data.apiKey` is immediately valid for subsequent requests
   using `Authorization: Bearer <apiKey>`.

## Errors

Since this endpoint requires no input parameters, no input validation is
performed. An error response is returned if an internal server error occurs,
such as a failure to connect to the database or insert a new client record. In
such cases, the client receives the `server.internal_error` error code.

| Status | `errorCode`             | Cause                        |
| ------ | ----------------------- | ---------------------------- |
| 404    | `request.not_found`     | API key issuance is disabled |
| 500    | `server.internal_error` | Internal server error        |
