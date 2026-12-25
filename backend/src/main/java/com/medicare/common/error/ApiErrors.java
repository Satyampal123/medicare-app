package com.medicare.common.error;

import com.medicare.auth.api.AuthController;
import com.medicare.common.request.RequestIds;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.RollbackException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ElementKind;
import jakarta.validation.Path;
import java.io.IOException;
import java.util.*;
import org.hibernate.StaleObjectStateException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.validation.Errors;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.databind.ObjectMapper;

@RestControllerAdvice
public class ApiErrors {
    private final ObjectMapper json;
    public ApiErrors(ObjectMapper json) { this.json = json; }

    public record Problem(String code, String message, Map<String,String> fieldErrors, String requestId) {}

    private static String responseId(HttpServletResponse response) {
        String header = response.getHeader(RequestIds.HEADER);
        if (header != null && header.matches("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")) {
            return header;
        }
        return UUID.randomUUID().toString();
    }

    private static Problem problem(ApiErrorCode code, Map<String,String> fields,
                                   HttpServletRequest request, HttpServletResponse response) {
        String id = RequestIds.get(request).map(UUID::toString).orElseGet(() -> responseId(response));
        response.setHeader(RequestIds.HEADER, id);
        return new Problem(code.externalCode(), code.defaultMessage(), fields, id);
    }

    // Spring Security writes directly, outside MVC, after the correlation filter.
    public void write(HttpServletResponse response, int status) throws IOException {
        ApiErrorCode code = switch (status) {
            case 400 -> ApiErrorCode.INVALID_INPUT;
            case 401 -> ApiErrorCode.UNAUTHORIZED;
            case 403 -> ApiErrorCode.FORBIDDEN;
            case 409 -> ApiErrorCode.RESOURCE_CONFLICT;
            case 415 -> ApiErrorCode.UNSUPPORTED_MEDIA;
            default -> ApiErrorCode.INTERNAL_SERVER_ERROR;
        };
        response.setStatus(code.status().value());
        response.setContentType("application/json");
        json.writeValue(response.getOutputStream(), problem(code, Map.of(), null, response));
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Problem> handleApiException(ApiException error, HttpServletRequest request,
                                               HttpServletResponse response) {
        ApiErrorCode code = error.errorCode();
        var fields = code == ApiErrorCode.RESOURCE_NOT_FOUND ? Map.<String,String>of() : error.fieldErrors();
        return ResponseEntity.status(code.status()).body(problem(code, fields, request, response));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<Problem> handleNoResourceFound(HttpServletRequest request, HttpServletResponse response) {
        ApiErrorCode code = ApiErrorCode.RESOURCE_NOT_FOUND;
        return ResponseEntity.status(code.status()).body(problem(code, Map.of(), request, response));
    }

    private static void invalid(Map<String,String> fields, String name) {
        // Exclude nested paths and map keys, which can include submitted data.
        if (name != null && name.matches("[a-zA-Z_][a-zA-Z0-9_-]*")) {
            fields.put(name, "Invalid value");
        }
    }

    private static void invalidFields(Map<String,String> fields, Errors errors) {
        errors.getFieldErrors().forEach(error -> invalid(fields, error.getField()));
    }

    private static boolean requestInput(MethodParameter parameter, Map<String,String> fields) {
        RequestParam query = parameter.getParameterAnnotation(RequestParam.class);
        PathVariable path = parameter.getParameterAnnotation(PathVariable.class);
        if (query == null && path == null) {
            return parameter.hasParameterAnnotation(RequestBody.class)
                    || parameter.hasParameterAnnotation(ModelAttribute.class)
                    || parameter.hasParameterAnnotation(RequestPart.class);
        }
        String name = query != null ? query.name() : path.name();
        if (name.isEmpty()) name = query != null ? query.value() : path.value();
        invalid(fields, name.isEmpty() ? parameter.getParameterName() : name);
        return true;
    }

    private static boolean clientMethodFailure(HandlerMethodValidationException error, Map<String,String> fields) {
        if (error.isForReturnValue() || !error.getCrossParameterValidationResults().isEmpty()) return false;
        var results = error.getParameterValidationResults();
        for (var result : results) {
            if (!requestInput(result.getMethodParameter(), fields)) return false;
            if (result instanceof ParameterErrors bean) invalidFields(fields, bean);
        }
        return !results.isEmpty();
    }

    // A service can throw the same Jakarta exception during a request. Require all
    // violations to refer to input parameters of the actual mapped controller method.
    private static boolean clientViolations(ConstraintViolationException error, HttpServletRequest request,
                                            Map<String,String> fields) {
        if (request == null || !(request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE)
                instanceof HandlerMethod handler) || error.getConstraintViolations().isEmpty()) return false;
        var method = handler.getMethod();
        // The mapping attribute can still refer to the controller by bean name.
        Object controller = handler.createWithResolvedBean().getBean();
        for (var violation : error.getConstraintViolations()) {
            if (violation.getRootBean() != controller) return false;
            var nodes = violation.getPropertyPath().iterator();
            if (!nodes.hasNext() || !(nodes.next() instanceof Path.MethodNode executable)
                    || executable.getKind() != ElementKind.METHOD
                    || !method.getName().equals(executable.getName())
                    || !Arrays.asList(method.getParameterTypes()).equals(executable.getParameterTypes())
                    || !nodes.hasNext() || !(nodes.next() instanceof Path.ParameterNode parameter)
                    || parameter.getKind() != ElementKind.PARAMETER) return false;
            int index = parameter.getParameterIndex();
            if (index < 0 || index >= method.getParameterCount()
                    || !requestInput(handler.getMethodParameters()[index], fields)) return false;
        }
        return true;
    }

    private static ApiErrorCode constraintCode(org.hibernate.exception.ConstraintViolationException failure,
                                               HttpServletRequest request) {
        // V1–V3 keys as reported by Hibernate on MySQL 8. Do not parse driver messages.
        if (failure.getKind() != ConstraintKind.UNIQUE || failure.getConstraintName() == null
                || failure.getSQLException() == null || failure.getSQLException().getErrorCode() != 1062) {
            return ApiErrorCode.INTERNAL_SERVER_ERROR;
        }
        return switch (failure.getConstraintName()) {
            case "users.email" -> request != null
                    && request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE) instanceof HandlerMethod handler
                    && handler.getMethod().getDeclaringClass() == AuthController.class
                    && handler.getMethod().getName().equals("register")
                    ? ApiErrorCode.EMAIL_EXISTS : ApiErrorCode.INTERNAL_SERVER_ERROR;
            case "categories.uk_categories_name", "medicines.uk_medicines_sku" -> ApiErrorCode.RESOURCE_CONFLICT;
            default -> ApiErrorCode.INTERNAL_SERVER_ERROR;
        };
    }

    private static ApiErrorCode persistenceCode(Throwable cause, HttpServletRequest request) {
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        while (cause != null && seen.add(cause)) {
            if (cause instanceof OptimisticLockingFailureException || cause instanceof OptimisticLockException
                    || cause instanceof StaleObjectStateException) {
                return ApiErrorCode.VERSION_CONFLICT;
            }
            if (cause instanceof DataIntegrityViolationException) {
                // Only accept the immediate Hibernate constraint, never an unrelated deeper cause.
                return cause.getCause() instanceof org.hibernate.exception.ConstraintViolationException constraint
                        ? constraintCode(constraint, request) : ApiErrorCode.INTERNAL_SERVER_ERROR;
            }
            if (cause instanceof org.hibernate.exception.ConstraintViolationException constraint) {
                return constraintCode(constraint, request);
            }
            if (!(cause instanceof TransactionSystemException || cause instanceof RollbackException
                    || cause instanceof JpaSystemException || cause.getClass() == PersistenceException.class)) {
                break;
            }
            cause = cause.getCause();
        }
        return ApiErrorCode.INTERNAL_SERVER_ERROR;
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Problem> handle(Exception error, HttpServletRequest request, HttpServletResponse response) {
        Map<String,String> fields = new TreeMap<>();
        ApiErrorCode code = ApiErrorCode.INTERNAL_SERVER_ERROR;
        if (error instanceof MethodArgumentNotValidException validation) {
            code = ApiErrorCode.INVALID_INPUT;
            invalidFields(fields, validation);
        } else if (error instanceof HandlerMethodValidationException validation) {
            if (clientMethodFailure(validation, fields)) code = ApiErrorCode.INVALID_INPUT;
        } else if (error instanceof ConstraintViolationException validation) {
            if (clientViolations(validation, request, fields)) code = ApiErrorCode.INVALID_INPUT;
        } else if (error instanceof MissingServletRequestParameterException missing) {
            code = ApiErrorCode.INVALID_INPUT;
            invalid(fields, missing.getParameterName());
        } else if (error instanceof MethodArgumentTypeMismatchException mismatch) {
            code = ApiErrorCode.INVALID_INPUT;
            invalid(fields, mismatch.getName());
        } else if (error instanceof HttpMessageNotReadableException || error instanceof IllegalArgumentException) {
            code = ApiErrorCode.INVALID_INPUT;
        } else if (error instanceof BadCredentialsException) {
            code = ApiErrorCode.UNAUTHORIZED;
        } else if (error instanceof org.springframework.web.HttpMediaTypeNotSupportedException) {
            code = ApiErrorCode.UNSUPPORTED_MEDIA;
        } else {
            code = persistenceCode(error, request);
        }
        Map<String,String> safeFields = code == ApiErrorCode.INVALID_INPUT
                ? Collections.unmodifiableMap(fields) : Map.of();
        return ResponseEntity.status(code.status()).body(problem(code, safeFields, request, response));
    }
}
