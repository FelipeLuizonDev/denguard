package com.denguard.shared.error;

import jakarta.validation.ConstraintViolationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Converte toda exceção que chega aos controllers no corpo de erro padronizado.
 * Nunca devolve detalhe técnico nem o valor enviado pelo cliente (R5 da T0.02).
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ApiErrorFactory errors;

    public GlobalExceptionHandler(ApiErrorFactory errors) {
        this.errors = errors;
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Object> handleApiException(ApiException ex, WebRequest request) {
        HttpHeaders headers = new HttpHeaders();
        if (ex instanceof TooManyAttemptsException tooMany) {
            headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(tooMany.retryAfterSeconds()));
        }
        return respond(ex.code(), ex.fields(), headers, request);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Object> handleConstraintViolation(ConstraintViolationException ex, WebRequest request) {
        Map<String, List<String>> messages = new TreeMap<>();
        ex.getConstraintViolations().forEach(violation -> {
            String path = violation.getPropertyPath().toString();
            String field = path.substring(path.lastIndexOf('.') + 1);
            messages.computeIfAbsent(field, key -> new ArrayList<>()).add(violation.getMessage());
        });
        return respond(ErrorCode.VALIDATION_FAILED, join(messages), new HttpHeaders(), request);
    }

    /**
     * Outra atualização confirmou antes com a mesma {@code version} (bloqueio otimista, ADR 0003): o cliente
     * precisa recarregar o recurso.
     */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<Object> handleOptimisticLocking(OptimisticLockingFailureException ex, WebRequest request) {
        return respond(ErrorCode.VERSION_CONFLICT, Map.of(), new HttpHeaders(), request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Object> handleAccessDenied(AccessDeniedException ex, WebRequest request) {
        return respond(ErrorCode.ACCESS_DENIED, Map.of(), new HttpHeaders(), request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
        log.error("Erro inesperado em {}", route(request), ex);
        return respond(ErrorCode.INTERNAL_ERROR, Map.of(), new HttpHeaders(), request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, List<String>> messages = new TreeMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            messages.computeIfAbsent(error.getField(), key -> new ArrayList<>())
                    .add(error.getDefaultMessage());
        }
        return respond(ErrorCode.VALIDATION_FAILED, join(messages), headers, request);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, List<String>> messages = new TreeMap<>();
        ex.getParameterValidationResults().forEach(result -> {
            String field = result.getMethodParameter().getParameterName();
            result.getResolvableErrors().stream()
                    .map(MessageSourceResolvable::getDefaultMessage)
                    .forEach(message -> messages.computeIfAbsent(field, key -> new ArrayList<>())
                            .add(message));
        });
        return respond(ErrorCode.VALIDATION_FAILED, join(messages), headers, request);
    }

    /**
     * Demais exceções padrão do Spring MVC: o código vem do status HTTP que o Spring escolheu.
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        ErrorCode code = codeFor(statusCode);
        if (code == ErrorCode.INTERNAL_ERROR) {
            log.error("Erro inesperado em {}", route(request), ex);
        }
        return respond(code, Map.of(), headers, request);
    }

    private static ErrorCode codeFor(HttpStatusCode status) {
        HttpStatus resolved = HttpStatus.resolve(status.value());
        if (resolved == null) {
            return status.is4xxClientError() ? ErrorCode.MALFORMED_REQUEST : ErrorCode.INTERNAL_ERROR;
        }
        return switch (resolved) {
            case NOT_FOUND -> ErrorCode.RESOURCE_NOT_FOUND;
            case METHOD_NOT_ALLOWED -> ErrorCode.METHOD_NOT_ALLOWED;
            case UNSUPPORTED_MEDIA_TYPE -> ErrorCode.UNSUPPORTED_MEDIA_TYPE;
            case UNAUTHORIZED -> ErrorCode.UNAUTHENTICATED;
            case FORBIDDEN -> ErrorCode.ACCESS_DENIED;
            // Upload acima do limite do multipart; a única rota multipart é a de denúncia, com foto.
            case CONTENT_TOO_LARGE -> ErrorCode.PHOTO_TOO_LARGE;
            default -> resolved.is4xxClientError() ? ErrorCode.MALFORMED_REQUEST : ErrorCode.INTERNAL_ERROR;
        };
    }

    private ResponseEntity<Object> respond(
            ErrorCode code, Map<String, String> fields, HttpHeaders headers, WebRequest request) {
        if (code != ErrorCode.INTERNAL_ERROR) {
            log.info("{} em {}", code, route(request));
        }
        HttpHeaders responseHeaders = new HttpHeaders();
        responseHeaders.addAll(headers);
        // Tipo fixo: o erro sai em JSON mesmo que o cliente peça outro formato.
        responseHeaders.setContentType(MediaType.APPLICATION_JSON);
        return new ResponseEntity<>(errors.create(code, fields), responseHeaders, code.status());
    }

    /** Une as mensagens de cada campo em ordem alfabética, para um resultado determinístico. */
    private static Map<String, String> join(Map<String, List<String>> messages) {
        Map<String, String> fields = new TreeMap<>();
        messages.forEach((field, list) -> fields.put(field, list.stream().sorted().collect(Collectors.joining("; "))));
        return fields;
    }

    /** Padrão da rota (ex.: /api/reports/{id}), nunca a URL com valores. */
    private static String route(WebRequest request) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,
                RequestAttributes.SCOPE_REQUEST);
        return pattern == null ? "-" : pattern.toString();
    }
}
