package hris.hrms.employee.port;

import hris.hrms.security.crypto.FieldCryptoProperties;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.InputStream;
import java.net.URI;
import java.util.Objects;

/**
 * Adapter RustFS berbasis AWS SDK S3 v2 (path-style access).
 */
@Component
public class S3DocumentStorageAdapter implements DocumentStoragePort {

    private final FieldCryptoProperties properties;
    private volatile S3Client s3Client;

    public S3DocumentStorageAdapter(FieldCryptoProperties properties) {
        this.properties = Objects.requireNonNull(properties);
    }

    @Override
    public void putObject(String storageKey, byte[] content, String contentType) {
        S3Client client = client();
        ensureBucketExists(client);
        client.putObject(
                PutObjectRequest.builder()
                        .bucket(properties.rustfsBucket())
                        .key(storageKey)
                        .contentType(contentType)
                        .build(),
                RequestBody.fromBytes(content)
        );
    }

    @Override
    public InputStream getObjectStream(String storageKey) {
        return client().getObject(
                GetObjectRequest.builder()
                        .bucket(properties.rustfsBucket())
                        .key(storageKey)
                        .build()
        );
    }

    @Override
    public void deleteObject(String storageKey) {
        client().deleteObject(
                DeleteObjectRequest.builder()
                        .bucket(properties.rustfsBucket())
                        .key(storageKey)
                        .build()
        );
    }

    private void ensureBucketExists(S3Client client) {
        try {
            client.headBucket(HeadBucketRequest.builder().bucket(properties.rustfsBucket()).build());
        } catch (NoSuchBucketException ex) {
            client.createBucket(CreateBucketRequest.builder().bucket(properties.rustfsBucket()).build());
        }
    }

    private S3Client client() {
        if (s3Client == null) {
            synchronized (this) {
                if (s3Client == null) {
                    s3Client = S3Client.builder()
                            .endpointOverride(URI.create(properties.rustfsEndpoint()))
                            .region(Region.of(properties.rustfsRegion()))
                            .credentialsProvider(StaticCredentialsProvider.create(
                                    AwsBasicCredentials.create(properties.rustfsAccessKey(), properties.rustfsSecretKey())
                            ))
                            .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                            .build();
                }
            }
        }
        return s3Client;
    }
}
