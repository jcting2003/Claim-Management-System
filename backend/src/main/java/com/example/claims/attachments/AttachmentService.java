package com.example.claims.attachments;

import com.example.claims.claims.*;
import com.example.claims.common.*;
import com.example.claims.identity.Actor;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.*;
import org.springframework.web.multipart.MultipartFile;

@Service
public class AttachmentService {
  private final Data d;
  private final ClaimAccess access;
  private final Path root;

  public AttachmentService(Data d, ClaimAccess access, @Value("${claims.upload-dir}") String root) {
    this.d = d;
    this.access = access;
    this.root = Path.of(root).toAbsolutePath().normalize();
  }

  @Transactional
  public Map<String, Object> upload(Actor a, UUID claim, MultipartFile file) throws IOException {
    access.read(a, claim);
    if (file.isEmpty() || file.getSize() > 10485760)
      throw new ApiException(413, "INVALID_FILE_SIZE", "File must contain 1 byte to 10 MiB.");
    byte[] header;
    try (var in = file.getInputStream()) {
      header = in.readNBytes(8);
    }
    String type;
    if (header.length >= 5
        && new String(header, 0, 5, java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-"))
      type = "application/pdf";
    else if (header.length >= 3
        && (header[0] & 255) == 255
        && (header[1] & 255) == 216
        && (header[2] & 255) == 255) type = "image/jpeg";
    else if (Arrays.equals(header, new byte[] {(byte) 137, 80, 78, 71, 13, 10, 26, 10}))
      type = "image/png";
    else
      throw new ApiException(
          415, "UNSUPPORTED_FILE", "Only JPEG, PNG and PDF evidence is accepted.");
    UUID id = UUID.randomUUID();
    Files.createDirectories(root);
    Path target = root.resolve(id.toString());
    try (var in = file.getInputStream()) {
      Files.copy(in, target);
    } catch (IOException e) {
      Files.deleteIfExists(target);
      throw e;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCompletion(int status) {
            if (status != STATUS_COMMITTED)
              try {
                Files.deleteIfExists(target);
              } catch (IOException ignored) {
              }
          }
        });
    var c = access.locked(a, claim);
    if (!ClaimRules.active((String) c.get("status")))
      throw ApiException.conflict("Evidence cannot be added after a decision.");
    if (d.db.queryForObject(
            "select count(*) from attachment where claim_id=?", Integer.class, claim)
        >= 10) throw ApiException.conflict("A claim can contain at most 10 attachments.");
    String original =
        Objects.toString(file.getOriginalFilename(), "evidence")
            .replaceAll("[\\\\/\\r\\n\\x00-\\x1f]", "_");
    if (original.length() > 200) original = original.substring(original.length() - 200);
    d.db.update(
        "insert into attachment(id,claim_id,uploader_id,storage_key,original_name,media_type,bytes) values(?,?,?,?,?,?,?)",
        id,
        claim,
        a.id(),
        id.toString(),
        original,
        type,
        file.getSize());
    return metadata(a, claim, id);
  }

  public Map<String, Object> metadata(Actor a, UUID claim, UUID id) {
    access.read(a, claim);
    return Data.camel(
        d.one(
            "select id,original_name,media_type,bytes,created_at from attachment where id=? and claim_id=?",
            id,
            claim));
  }

  public Map<String, Object> list(Actor a, UUID claim, int page, int size) {
    access.read(a, claim);
    return d.page(
        "select id,original_name,media_type,bytes,created_at from attachment where claim_id=? order by created_at,id",
        List.of(claim),
        page,
        size);
  }

  public Path path(Actor a, UUID claim, UUID id) {
    metadata(a, claim, id);
    Path path = root.resolve(id.toString());
    if (!Files.isRegularFile(path)) throw ApiException.missing();
    return path;
  }
}
