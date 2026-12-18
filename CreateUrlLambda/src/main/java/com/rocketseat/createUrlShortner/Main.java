package com.rocketseat.createUrlShortner;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

public class Main implements RequestHandler<Map<String, Object>, Map<String, Object>> {

    // Nome do bucket usado nas aulas. Na sua conta, defina a variável de ambiente BUCKET_NAME na Lambda.
    private static final String DEFAULT_BUCKET_NAME = "url-shortener-storage-lambda";

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final S3Client s3Client;

    private final String bucketName;

    public Main() {
        this(S3Client.builder().build(), System.getenv("BUCKET_NAME"));
    }

    Main(S3Client s3Client, String bucketName) {
        this.s3Client = s3Client;
        this.bucketName = (bucketName == null || bucketName.isBlank()) ? DEFAULT_BUCKET_NAME : bucketName;
    }

    @Override
    public Map<String, Object> handleRequest(Map<String, Object> input, Context context) {
        String body = readBody(input);
        if (body == null || body.isBlank()) {
            return errorResponse(400, "Invalid input: request body is required.");
        }

        Map<String, Object> bodyMap;
        try {
            bodyMap = objectMapper.readValue(body, new TypeReference<Map<String, Object>>() {});
        } catch (Exception exception) {
            return errorResponse(400, "Error parsing JSON body.");
        }

        if (bodyMap == null) {
            return errorResponse(400, "Invalid input: request body is required.");
        }

        String originalUrl = asText(bodyMap.get("originalUrl"));
        String expirationTime = asText(bodyMap.get("expirationTime"));

        if (!isValidUrl(originalUrl)) {
            return errorResponse(400, "Invalid input: 'originalUrl' must be a valid http or https URL.");
        }

        long expirationTimeInSeconds;
        try {
            expirationTimeInSeconds = Long.parseLong(expirationTime);
        } catch (NumberFormatException | NullPointerException exception) {
            return errorResponse(400, "Invalid input: 'expirationTime' must be a Unix timestamp in seconds.");
        }

        long currentTimeInSeconds = System.currentTimeMillis() / 1000;
        if (expirationTimeInSeconds <= currentTimeInSeconds) {
            return errorResponse(400, "Invalid input: 'expirationTime' must be in the future.");
        }

        String shortUrlCode = UUID.randomUUID().toString().substring(0, 8);

        UrlData urlData = new UrlData(originalUrl, expirationTimeInSeconds);

        try {
            String urlDataJson = objectMapper.writeValueAsString(urlData);

            PutObjectRequest request = PutObjectRequest.builder()
                    .bucket(bucketName)
                    .key(shortUrlCode + ".json")
                    .contentType("application/json")
                    .build();

            s3Client.putObject(request, RequestBody.fromString(urlDataJson));
        } catch (Exception exception) {
            log(context, "Error saving data to S3: " + exception.getMessage());
            return errorResponse(500, "Error saving data to S3.");
        }

        Map<String, Object> response = new HashMap<>();
        response.put("code", shortUrlCode);

        return response;
    }

    private String readBody(Map<String, Object> input) {
        if (input == null || input.get("body") == null) {
            return null;
        }

        String body = input.get("body").toString();

        // O API Gateway pode mandar o corpo em Base64, dependendo do Content-Type da requisição
        if (Boolean.TRUE.equals(input.get("isBase64Encoded"))) {
            try {
                return new String(Base64.getDecoder().decode(body), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException exception) {
                return null;
            }
        }

        return body;
    }

    private String asText(Object value) {
        return value == null ? null : value.toString().trim();
    }

    private boolean isValidUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }

        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme();
            return ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) && uri.getHost() != null;
        } catch (Exception exception) {
            return false;
        }
    }

    private Map<String, Object> errorResponse(int statusCode, String message) {
        Map<String, Object> response = new HashMap<>();
        response.put("statusCode", statusCode);
        response.put("body", message);
        return response;
    }

    private void log(Context context, String message) {
        if (context != null && context.getLogger() != null) {
            context.getLogger().log(message);
        }
    }
}
