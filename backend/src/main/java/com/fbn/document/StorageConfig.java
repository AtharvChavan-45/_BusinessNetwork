package com.fbn.document;

import com.fbn.config.FbnProperties;
import io.minio.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Configuration
public class StorageConfig {
    private static final Logger log = LoggerFactory.getLogger(StorageConfig.class);

    @Bean
    public StorageProvider storageProvider(FbnProperties props) {
        var s = props.storage();
        if ("supabase".equalsIgnoreCase(s.provider())) {
            log.info("Document storage: Supabase Storage at {} bucket {}", s.supabaseUrl(), s.bucket());
            return new SupabaseStorage(s.supabaseUrl(), s.supabaseServiceKey(), s.bucket());
        }
        if ("minio".equalsIgnoreCase(s.provider())) {
            MinioClient client = MinioClient.builder().endpoint(s.minioEndpoint()).credentials(s.minioAccessKey(), s.minioSecretKey()).build();
            log.info("Document storage: MinIO at {} bucket {}", s.minioEndpoint(), s.bucket());
            return new MinioStorage(client, s.bucket());
        }
        Path root = Path.of(s.localDir()).toAbsolutePath().normalize();
        log.info("Document storage: local filesystem at {}", root);
        return new LocalStorage(root);
    }

    static final class LocalStorage implements StorageProvider {
        private final Path root;

        LocalStorage(Path root) {
            this.root = root;
            try {
                Files.createDirectories(root);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private Path resolve(String key) {
            Path p = root.resolve(key).normalize();
            if (!p.startsWith(root)) throw new IllegalArgumentException("Invalid storage key");
            return p;
        }

        public void put(String key, byte[] content, String contentType) {
            try {
                Path p = resolve(key);
                Files.createDirectories(p.getParent());
                Files.write(p, content);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        public InputStream get(String key) {
            try {
                return Files.newInputStream(resolve(key));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        public String name() { return "local"; }
    }

    static final class MinioStorage implements StorageProvider {
        private final MinioClient client;
        private final String bucket;
        private volatile boolean bucketReady;

        MinioStorage(MinioClient client, String bucket) {
            this.client = client;
            this.bucket = bucket;
        }

        private void ensureBucket() throws Exception {
            if (bucketReady) return;
            if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
                client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
            }
            bucketReady = true;
        }

        public void put(String key, byte[] content, String contentType) {
            try {
                ensureBucket();
                client.putObject(PutObjectArgs.builder().bucket(bucket).object(key)
                        .stream(new ByteArrayInputStream(content), content.length, -1).contentType(contentType).build());
            } catch (Exception e) {
                throw new IllegalStateException("Could not store file in MinIO: " + e.getMessage(), e);
            }
        }

        public InputStream get(String key) {
            try {
                return client.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build());
            } catch (Exception e) {
                throw new IllegalStateException("Could not read file from MinIO", e);
            }
        }

        public String name() { return "minio"; }
    }
}
