package com.reservo.backend.config;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.firestore.Firestore;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.cloud.FirestoreClient;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Configuration
public class FirebaseConfig {

    @Value("${firebase.service.account.json:}")
    private String serviceAccountConfig;

    @Bean
    public FirebaseApp firebaseApp() {
        try {
            // Reuse existing Firebase instance if already initialized
            if (!FirebaseApp.getApps().isEmpty()) {
                log.info("Firebase already initialized.");
                return FirebaseApp.getInstance();
            }

            InputStream serviceAccount = resolveServiceAccountStream();

            GoogleCredentials credentials;
            if (serviceAccount != null) {
                credentials = GoogleCredentials.fromStream(serviceAccount);
            } else {
                log.warn("No service account credentials file found. Falling back to application default credentials.");
                credentials = GoogleCredentials.getApplicationDefault();
            }

            FirebaseOptions options = FirebaseOptions.builder()
                    .setCredentials(credentials)
                    .build();

            FirebaseApp app = FirebaseApp.initializeApp(options);

            log.info("========================================");
            log.info("Firebase initialized successfully");
            log.info("Firestore connection ready");
            log.info("========================================");

            return app;

        } catch (Exception e) {
            log.error("========================================");
            log.error("Firebase initialization failed");
            log.error("Error: {}", e.getMessage());
            log.error("========================================");

            throw new RuntimeException("Could not initialize Firebase", e);
        }
    }

    private InputStream resolveServiceAccountStream() {
        try {
            // 1. Check local file paths first (supports case-variations and backend/ folder)
            String[] candidatePaths = {
                "serviceAccountKey.json",
                "ServiceAccountKey.json",
                "backend/serviceAccountKey.json",
                "backend/ServiceAccountKey.json",
                "src/main/resources/serviceAccountKey.json",
                "backend/src/main/resources/serviceAccountKey.json"
            };

            for (String path : candidatePaths) {
                File file = new File(path);
                if (file.exists() && file.isFile()) {
                    log.info("Loading Firebase credentials from file: {}", file.getAbsolutePath());
                    return new FileInputStream(file);
                }
            }

            // 2. Check classpath
            ClassPathResource classPathResource = new ClassPathResource("serviceAccountKey.json");
            if (classPathResource.exists()) {
                log.info("Loading Firebase credentials from classpath resource: serviceAccountKey.json");
                return classPathResource.getInputStream();
            }

            ClassPathResource classPathResourceCap = new ClassPathResource("ServiceAccountKey.json");
            if (classPathResourceCap.exists()) {
                log.info("Loading Firebase credentials from classpath resource: ServiceAccountKey.json");
                return classPathResourceCap.getInputStream();
            }

            // 3. Check injected property / env variable (FIREBASE_SERVICE_ACCOUNT_JSON)
            if (serviceAccountConfig != null && !serviceAccountConfig.isBlank()) {
                String trimmed = serviceAccountConfig.trim();
                File file = new File(trimmed);
                if (file.exists() && file.isFile()) {
                    log.info("Loading Firebase credentials from configured path: {}", file.getAbsolutePath());
                    return new FileInputStream(file);
                }
                if (trimmed.startsWith("{")) {
                    log.info("Loading Firebase credentials from JSON environment variable / property string");
                    return new ByteArrayInputStream(trimmed.getBytes(StandardCharsets.UTF_8));
                }
            }
        } catch (Exception e) {
            log.warn("Failed to resolve Firebase service account stream: {}", e.getMessage());
        }

        return null;
    }

    // Firestore owns background gRPC threads and is shared by the FirebaseApp.
    // Do not let Spring call Firestore.close() when a DevTools/restart context is
    // destroyed; that closes the shared client and the next context receives a
    // "Firestore client has already been closed" instance. FirebaseApp remains the
    // lifecycle owner of the client.
    @Bean(destroyMethod = "")
    public Firestore firestore(FirebaseApp firebaseApp) {
        return FirestoreClient.getFirestore(firebaseApp);
    }
}