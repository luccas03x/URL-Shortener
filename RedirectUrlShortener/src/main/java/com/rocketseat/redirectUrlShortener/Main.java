package com.rocketseat.redirectUrlShortener;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

public class Main implements RequestHandler<Map<String, Object>, Map<String, Object>> {

    // Nome do bucket usado nas aulas. Na sua conta, defina a variável de ambiente BUCKET_NAME na Lambda.
    private static final String DEFAULT_BUCKET_NAME = "url-shortener-storage-lambda";

    private static final Pattern VALID_CODE = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private final S3Client s3Client;

    private final ObjectMapper objectMapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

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
        String shortUrlCode = extractShortUrlCode(input);

        if (shortUrlCode == null || shortUrlCode.isEmpty()) {
            return errorResponse(400, "Invalid input: 'shortUrlCode' is required.");
        }

        if (!VALID_CODE.matcher(shortUrlCode).matches()) {
            return errorResponse(400, "Invalid input: 'shortUrlCode' is not valid.");
        }

        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .bucket(bucketName)
                .key(shortUrlCode + ".json")
                .build();

        UrlData urlData;

        try (ResponseInputStream<GetObjectResponse> s3ObjectStream = s3Client.getObject(getObjectRequest)) {
            urlData = objectMapper.readValue(s3ObjectStream, UrlData.class);
        } catch (NoSuchKeyException e) {
            return errorResponse(404, "This URL was not found.");
        } catch (Exception e) {
            log(context, "Error fetching or deserializing URL data: " + e.getMessage());
            return errorResponse(500, "Error fetching URL data.");
        }

        if (urlData == null || urlData.getOriginalUrl() == null || urlData.getOriginalUrl().isBlank()) {
            return errorResponse(500, "Error fetching URL data.");
        }

        long currentTimeInSeconds = System.currentTimeMillis() / 1000;

        Map<String, Object> response = new HashMap<>();

        // cenario onde a URL expirou
        if (urlData.getExpirationTime() < currentTimeInSeconds) {
            response.put("statusCode", 410);
            response.put("body", "This URL has expired.");
            return response;
        }

        // cenario onde a URL ainda é válida
        response.put("statusCode", 302);
        Map<String, String> headers = new HashMap<>();
        headers.put("Location", urlData.getOriginalUrl());
        response.put("headers", headers);

        return response;
    }

    @SuppressWarnings("unchecked")
    private String extractShortUrlCode(Map<String, Object> input) {
        if (input == null) {
            return null;
        }

        // Rota /{urlCode} do API Gateway: o código vem pronto em pathParameters
        Object pathParameters = input.get("pathParameters");
        if (pathParameters instanceof Map) {
            Object urlCode = ((Map<String, Object>) pathParameters).get("urlCode");
            if (urlCode != null && !urlCode.toString().isBlank()) {
                return urlCode.toString().trim();
            }
        }

        // Sem pathParameters, usa o último pedaço do rawPath.
        // Num estágio que não é o $default, o rawPath vem com o nome dele (ex.: /producao/abc123)
        Object rawPath = input.get("rawPath");
        if (rawPath == null) {
            return null;
        }

        String path = rawPath.toString().trim();
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }

        return path.substring(path.lastIndexOf('/') + 1);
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
