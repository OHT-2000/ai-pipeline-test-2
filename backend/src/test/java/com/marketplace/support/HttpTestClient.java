package com.marketplace.support;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * Minimal JDK HTTP client for end-to-end tests against the random server port.
 */
public final class HttpTestClient {

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final String baseUrl;

    public HttpTestClient(int port) {
        this.baseUrl = "http://localhost:" + port;
    }

    public Response get(String path) {
        return exchange("GET", path, Map.of(), null);
    }

    public Response get(String path, Map<String, String> headers) {
        return exchange("GET", path, headers, null);
    }

    /**
     * Downloads a binary body without decoding it as text.
     *
     * @param path request path
     * @param headers extra headers, usually authorization
     * @return captured binary response
     */
    public BinaryResponse getBytes(String path, Map<String, String> headers) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(Duration.ofSeconds(30));
        headers.forEach(builder::header);
        builder.GET();
        try {
            HttpResponse<byte[]> response = client.send(builder.build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            return new BinaryResponse(response.statusCode(), response.headers(), response.body());
        } catch (IOException ex) {
            throw new IllegalStateException("HTTP call failed: GET " + path, ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("HTTP call interrupted: GET " + path, ex);
        }
    }

    public Response post(String path, String body, Map<String, String> headers) {
        return exchange("POST", path, headers, body);
    }


    /**
     * Sends a multipart form with one binary file and text fields.
     *
     * @param path request path
     * @param headers extra headers, usually authorization
     * @param fields text form fields
     * @param fieldName file form field name
     * @param filename client filename (never used for storage)
     * @param contentType declared file content type
     * @param content file bytes
     * @return captured response
     */
    public Response multipart(String path, Map<String, String> headers, Map<String, String> fields,
            String fieldName, String filename, String contentType, byte[] content) {
        String boundary = "----marketplace-" + java.util.UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        try {
            for (Map.Entry<String, String> field : fields.entrySet()) {
                body.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
                body.write(("Content-Disposition: form-data; name=\"" + field.getKey() + "\"\r\n\r\n")
                        .getBytes(StandardCharsets.UTF_8));
                body.write(field.getValue().getBytes(StandardCharsets.UTF_8));
                body.write("\r\n".getBytes(StandardCharsets.UTF_8));
            }
            body.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
            body.write(("Content-Disposition: form-data; name=\"" + fieldName + "\"; filename=\"" + filename
                    + "\"\r\n").getBytes(StandardCharsets.UTF_8));
            body.write(("Content-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            body.write(content);
            body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException ex) {
            throw new IllegalStateException("Could not build multipart body", ex);
        }
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(Duration.ofSeconds(30));
        headers.forEach(builder::header);
        builder.header("Content-Type", "multipart/form-data; boundary=" + boundary);
        builder.POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
        try {
            HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            return new Response(response.statusCode(), response.headers(), response.body());
        } catch (IOException ex) {
            throw new IllegalStateException("HTTP multipart call failed: " + path, ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("HTTP multipart call interrupted: " + path, ex);
        }
    }

    public Response exchange(String method, String path, Map<String, String> headers, String body) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(Duration.ofSeconds(30));
        headers.forEach(builder::header);
        HttpRequest.BodyPublisher publisher = body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body);
        builder.method(method, publisher);
        try {
            HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            return new Response(response.statusCode(), response.headers(), response.body());
        } catch (IOException ex) {
            throw new IllegalStateException("HTTP call failed: " + method + " " + path, ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("HTTP call interrupted: " + method + " " + path, ex);
        }
    }

    /**
     * Captured HTTP response.
     *
     * @param status status code
     * @param headers response headers
     * @param body response body
     */
    public record Response(int status, java.net.http.HttpHeaders headers, String body) {

        public String header(String name) {
            return headers.firstValue(name).orElse(null);
        }

        public String contentType() {
            return header("Content-Type");
        }
    }

    /**
     * Captured binary HTTP response.
     *
     * @param status status code
     * @param headers response headers
     * @param body raw response bytes
     */
    public record BinaryResponse(int status, java.net.http.HttpHeaders headers, byte[] body) {

        public String header(String name) {
            return headers.firstValue(name).orElse(null);
        }
    }
}
