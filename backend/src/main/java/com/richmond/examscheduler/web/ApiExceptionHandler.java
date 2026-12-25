package com.richmond.examscheduler.web;

import com.richmond.examscheduler.service.TimetableService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.util.unit.DataSize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.io.IOException;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(TimetableService.TimetableParseException.class)
    public ProblemDetail onParseFailure(TimetableService.TimetableParseException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail onValidationFailure(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getDefaultMessage())
                .orElse("Invalid request.");
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, message);
    }

    private final DataSize uploadLimit;

    public ApiExceptionHandler(@Value("${spring.servlet.multipart.max-file-size:1MB}") DataSize uploadLimit) {
        this.uploadLimit = uploadLimit;
    }

    /**
     * Names {@code spring.servlet.multipart.max-file-size}, whatever it is set
     * to. The only upload is a Proof of Registration, which is a few hundred KB.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ProblemDetail onFileTooLarge(MaxUploadSizeExceededException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONTENT_TOO_LARGE,
                "That PDF is over %d MB. A Proof of Registration is much smaller, so check it's the right file."
                        .formatted(Math.max(1, uploadLimit.toMegabytes())));
    }

    /** Malformed JSON, or a date or time that is not one. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail onUnreadableRequest(HttpMessageNotReadableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "The request could not be read.");
    }

    @ExceptionHandler(IOException.class)
    public ProblemDetail onUnreadablePdf(IOException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT,
                "That file could not be read as a PDF.");
    }
}
