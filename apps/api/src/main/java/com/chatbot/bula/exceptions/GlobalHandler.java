package com.chatbot.bula.exceptions;

import jakarta.persistence.EntityNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalHandler {

    @ExceptionHandler(EntityNotFoundException.class)
    public ResponseEntity<Void> handleEntityNotFound() {
        return ResponseEntity
                .notFound()
                .build();
    }

    @ExceptionHandler(TitleGenerationException.class)
    public ResponseEntity<Void> handleTitleGeneration() {
        return ResponseEntity
                .status(HttpStatus.BAD_GATEWAY)
                .build();
    }

}
