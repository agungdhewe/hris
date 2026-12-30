package hris.hrms.employee.port;

import java.io.InputStream;

/**
 * Port penyimpanan dokumen privat (RustFS / S3-compatible).
 */
public interface DocumentStoragePort {

    void putObject(String storageKey, byte[] content, String contentType);

    InputStream getObjectStream(String storageKey);

    void deleteObject(String storageKey);
}
