package com.example.claims.common;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.*;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class Errors {
  @ExceptionHandler(ApiException.class)
  public ResponseEntity<ProblemDetail> handle(ApiException e, HttpServletRequest request) {
    ProblemDetail p =
        ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(e.status), e.getMessage());
    p.setType(URI.create("urn:claims:problem:" + e.code.toLowerCase().replace('_', '-')));
    p.setProperty("code", e.code);
    p.setProperty("fieldErrors", List.of());
    p.setProperty("traceId", UUID.randomUUID().toString());
    p.setInstance(URI.create(request.getRequestURI()));
    return ResponseEntity.status(e.status).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(p);
  }

  @ExceptionHandler({
    MethodArgumentNotValidException.class,
    HttpMessageNotReadableException.class,
    MethodArgumentTypeMismatchException.class
  })
  public ResponseEntity<ProblemDetail> validation(Exception e, HttpServletRequest r) {
    return handle(ApiException.invalid("Invalid request fields or format."), r);
  }

  @ExceptionHandler(MaxUploadSizeExceededException.class)
  public ResponseEntity<ProblemDetail> upload(Exception e, HttpServletRequest r) {
    return handle(new ApiException(413, "FILE_TOO_LARGE", "File exceeds 10 MiB."), r);
  }
}
