package vn.ticketbox.catalog.internal;

import java.net.URI;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Component
public class CoverStorage {
    private final String endpoint;
    private final String bucket;
    private final String publicBase;
    private final String accessKey;
    private final String secretKey;
    private final String region;

    public CoverStorage(
            @Value("${S3_ENDPOINT:http://127.0.0.1:9000}") String endpoint,
            @Value("${S3_BUCKET:event-covers}") String bucket,
            @Value("${S3_PUBLIC_BASE_URL:}") String publicBase,
            @Value("${S3_ACCESS_KEY:}") String accessKey,
            @Value("${S3_SECRET_KEY:}") String secretKey,
            @Value("${S3_REGION:us-east-1}") String region) {
        this.endpoint = endpoint.replaceAll("/+$", "");
        this.bucket = bucket;
        this.publicBase =
                publicBase.isBlank()
                        ? this.endpoint + "/" + bucket
                        : publicBase.replaceAll("/+$", "");
        this.accessKey = accessKey;
        this.secretKey = secretKey;
        this.region = region;
    }

    public String store(String key, String contentType, byte[] bytes) {
        try (S3Client client = client()) {
            client.putObject(
                    request -> request.bucket(bucket).key(key).contentType(contentType),
                    RequestBody.fromBytes(bytes));
        }
        return publicUrl(key);
    }

    public String publicUrl(String key) {
        if (key == null || key.isBlank()) return null;
        // Meilisearch can still contain path-style URLs until the next reindex.
        return publicBase + "/" + key.replaceFirst("^https?://[^/]+/[^/]+/", "");
    }

    public void delete(String key) {
        try (S3Client client = client()) {
            client.deleteObject(request -> request.bucket(bucket).key(key));
        }
    }

    private S3Client client() {
        var builder =
                S3Client.builder()
                        .endpointOverride(URI.create(endpoint))
                        .region(Region.of(region))
                        .forcePathStyle(true)
                        .overrideConfiguration(
                                config -> config.apiCallTimeout(Duration.ofSeconds(10)));
        if (!accessKey.isBlank() && !secretKey.isBlank()) {
            builder.credentialsProvider(
                    StaticCredentialsProvider.create(
                            AwsBasicCredentials.create(accessKey, secretKey)));
        }
        return builder.build();
    }
}
