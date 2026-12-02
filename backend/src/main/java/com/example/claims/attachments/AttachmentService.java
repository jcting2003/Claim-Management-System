package com.example.claims.attachments;

import com.example.claims.claims.*;
import com.example.claims.common.*;
import com.example.claims.identity.Actor;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.*;
import org.springframework.web.multipart.MultipartFile;

@Service
public class AttachmentService {
  private static final Logger log = LoggerFactory.getLogger(AttachmentService.class);
  static final String FIELDS =
      "id,original_name,media_type,bytes,created_at,requirement_id,review_status,review_reason,current,replaces_attachment_id";
  private final ChecklistService checklist;
  private final Idempotency idem;
  private final Data d;
  private final ClaimAccess access;
  private final Path root;

  public AttachmentService(
      Data d,
      ClaimAccess access,
      ChecklistService checklist,
      Idempotency idem,
      @Value("${claims.upload-dir}") String root) {
    this.d = d;
    this.checklist = checklist;
    this.idem = idem;
    this.access = access;
    this.root = Path.of(root).toAbsolutePath().normalize();
  }

  @Transactional
  public Map<String, Object> upload(
      Actor a,
      UUID claim,
      MultipartFile file,
      UUID requirement,
      UUID replaces,
      String version,
      String key)
      throws IOException {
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
    String digest;
    try (var in = file.getInputStream()) {
      var hash = java.security.MessageDigest.getInstance("SHA-256");
      try (var hashing = new java.security.DigestInputStream(in, hash)) {
        hashing.transferTo(OutputStream.nullOutputStream());
      }
      digest = HexFormat.of().formatHex(hash.digest());
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
    var c = access.locked(a, claim);
    String name = Objects.toString(file.getOriginalFilename(), "evidence");
    return idem.run(
        a.id(),
        claim + ":upload",
        key,
        Arrays.asList(requirement, replaces, name, digest),
        () -> {
          ChecklistService.editable(c, version);
          UUID item = requirement;
          if (item == null) {
            if (!Boolean.TRUE.equals(c.get("legacy_checklist")))
              throw ApiException.invalid("Choose a document requirement.");
            item =
                (UUID)
                    d.one(
                            "select id from document_requirement where claim_id=? and code='OTHER'",
                            claim)
                        .get("id");
          }
          d.one("select id from document_requirement where id=? and claim_id=?", item, claim);
          if (replaces != null) {
            var prior =
                d.one(
                    "select current,review_status from attachment where id=? and claim_id=? and requirement_id=?",
                    replaces,
                    claim,
                    item);
            if (!Boolean.TRUE.equals(prior.get("current"))
                || !"REJECTED".equals(prior.get("review_status")))
              throw ApiException.conflict("Only a current rejected file can be replaced.");
            d.db.update("update attachment set current=false where id=?", replaces);
          }
          if (d.db.queryForObject(
                  "select count(*) from attachment where claim_id=?", Integer.class, claim)
              >= 100)
            throw ApiException.conflict(
                "Claim storage limit of 100 files reached. Contact the PIC.");
          if (d.db.queryForObject(
                  "select count(*) from attachment where requirement_id=? and current",
                  Integer.class,
                  item)
              >= 10) throw ApiException.conflict("This document already has 10 current files.");
          UUID id = UUID.randomUUID();
          Path target = root.resolve(id.toString());
          try {
            Files.createDirectories(root);
            Files.createFile(target);
          } catch (IOException e) {
            throw new UncheckedIOException(e);
          }
          TransactionSynchronizationManager.registerSynchronization(
              new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                  if (status != STATUS_COMMITTED)
                    try {
                      Files.deleteIfExists(target);
                    } catch (IOException e) {
                      log.warn("Failed to delete rolled-back attachment with storage ID {}", id, e);
                    }
                }
              });
          try (var input = file.getInputStream();
              var output = Files.newOutputStream(target, StandardOpenOption.WRITE)) {
            input.transferTo(output);
          } catch (IOException e) {
            throw new UncheckedIOException(e);
          }
          String original =
              Objects.toString(file.getOriginalFilename(), "evidence")
                  .replaceAll("[\\\\/\\r\\n\\x00-\\x1f]", "_");
          if (original.length() > 200) original = original.substring(original.length() - 200);
          d.db.update(
              "insert into attachment(id,claim_id,uploader_id,storage_key,original_name,media_type,bytes,requirement_id,replaces_attachment_id) values(?,?,?,?,?,?,?,?,?)",
              id,
              claim,
              a.id(),
              id.toString(),
              original,
              type,
              file.getSize(),
              item,
              replaces);
          d.db.update(
              "update document_requirement set deferred=false,defer_reason=null where id=?", item);
          checklist.changed(a, c, item, id, "DOCUMENT_UPLOADED", "Uploaded " + original);
          var response = metadata(a, claim, id);
          response.put("claimVersion", ((Number) c.get("version")).longValue() + 1);
          return response;
        });
  }

  public Map<String, Object> metadata(Actor a, UUID claim, UUID id) {
    access.read(a, claim);
    return Data.camel(
        d.one("select " + FIELDS + " from attachment where id=? and claim_id=?", id, claim));
  }

  public Map<String, Object> list(Actor a, UUID claim, int page, int size) {
    access.read(a, claim);
    return d.page(
        "select " + FIELDS + " from attachment where claim_id=? order by created_at,id",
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
