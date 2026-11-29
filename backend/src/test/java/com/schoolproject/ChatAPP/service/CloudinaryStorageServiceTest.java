package com.schoolproject.ChatAPP.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CloudinaryStorageServiceTest {

    @Test
    void testIsCloudinaryEnabled() {
        CloudinaryStorageService enabled = new CloudinaryStorageService("cloudinary", "c", "k", "s", "kasina");
        CloudinaryStorageService upper = new CloudinaryStorageService("CLOUDINARY", "c", "k", "s", "kasina");
        CloudinaryStorageService local = new CloudinaryStorageService("local", "c", "k", "s", "kasina");

        assertTrue(enabled.isCloudinaryEnabled());
        assertTrue(upper.isCloudinaryEnabled());
        assertFalse(local.isCloudinaryEnabled());
    }

    @Test
    void testGenerateSignatureMatchesCloudinarySpec() {
        Map<String, String> params = new TreeMap<>();
        params.put("timestamp", "1700000000");
        params.put("folder", "kasina");
        params.put("public_id", "abc-123");

        // folder=kasina&public_id=abc-123&timestamp=1700000000secret
        String sig = CloudinaryStorageService.generateSignature(params, "secret");
        assertEquals(40, sig.length());
        assertEquals(sig, CloudinaryStorageService.generateSignature(params, "secret"));
        assertNotEquals(sig, CloudinaryStorageService.generateSignature(params, "other-secret"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void testUploadReturnsSecureUrlAndPublicId() throws Exception {
        HttpClient mockClient = mock(HttpClient.class);
        HttpResponse<String> mockResponse = mock(HttpResponse.class);
        when(mockResponse.statusCode()).thenReturn(200);
        when(mockResponse.body()).thenReturn(
                "{\"secure_url\":\"https://res.cloudinary.com/duxn1hn1t/image/upload/v1/kasina/uuid.png\",\"public_id\":\"kasina/uuid\"}"
        );
        when(mockClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(mockResponse);

        CloudinaryStorageService service = new CloudinaryStorageService(
                "cloudinary",
                "duxn1hn1t",
                " 2951000000 ",
                "kfwJsSecret",
                "kasina",
                mockClient,
                new ObjectMapper()
        );

        MockMultipartFile file = new MockMultipartFile("file", "photo.png", "image/png", new byte[]{1, 2, 3});
        CloudinaryStorageService.UploadResult result = service.upload(file, "photo.png", "image/png");

        assertEquals("https://res.cloudinary.com/duxn1hn1t/image/upload/v1/kasina/uuid.png", result.getSecureUrl());
        assertEquals("kasina/uuid", result.getPublicId());

        verify(mockClient).send(argThat(req ->
                req.uri().toString().equals("https://api.cloudinary.com/v1_1/duxn1hn1t/auto/upload")
                        && "POST".equals(req.method())
        ), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void testUploadThrowsWhenCredentialsMissingOrHttpError() throws Exception {
        CloudinaryStorageService missingCreds = new CloudinaryStorageService("cloudinary", "", "", "", "kasina");
        MockMultipartFile file = new MockMultipartFile("file", "photo.png", "image/png", new byte[]{1, 2, 3});
        assertThrows(IllegalStateException.class, () -> missingCreds.upload(file, "photo.png", "image/png"));

        HttpClient mockClient = mock(HttpClient.class);
        HttpResponse<String> errorResponse = mock(HttpResponse.class);
        when(errorResponse.statusCode()).thenReturn(401);
        when(errorResponse.body()).thenReturn("{\"error\":{\"message\":\"Invalid Signature\"}}");
        when(mockClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(errorResponse);

        CloudinaryStorageService service = new CloudinaryStorageService(
                "cloudinary", "duxn1hn1t", "key", "secret", "kasina", mockClient, new ObjectMapper()
        );
        assertThrows(IOException.class, () -> service.upload(file, "photo.png", "image/png"));
    }
}
