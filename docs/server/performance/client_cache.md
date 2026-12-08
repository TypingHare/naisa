# Client Cache

In our service, almost all endpoints require authorization. For each request to
these endpoints, the authorization interceptor extracts the API key from the
`Authorization` header and looks up the client record in the database. A single
client can make thousands of requests in a short period of time, and repeatedly
querying the database for the same API key is time-consuming.

To avoid repeated database lookups, we introduced a client cache that stores
client objects in memory. After extracting the API key from the header, the
authorization interceptor checks the cache for a matching client object. If it
finds one, it returns the object immediately. Otherwise, it looks up the client
in the database and caches the object if the lookup succeeds.

Because no endpoints allow clients to update their information, cached client
objects never need to be invalidated.

See `server/src/main/java/com/naisa/interceptor/AuthorizationInterceptor.java`
for more details.
