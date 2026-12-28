package com.soukly.messaging.web;

import java.net.URI;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.soukly.common.error.ProblemDetails;
import com.soukly.common.web.SouklyHeaders;
import com.soukly.messaging.conversation.ConversationNotFoundException;
import com.soukly.messaging.conversation.ConversationRefusedException;
import com.soukly.messaging.conversation.LimitReachedException;
import com.soukly.messaging.directory.DependencyUnavailableException;
import com.soukly.messaging.moderation.NoOpenReportException;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Turns every error into the Soukly {@code application/problem+json} format (SETUP-06). Request bodies are never
 * logged: they carry private messages.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** Member of a {@code validation-failed} problem: the invalid fields. */
    static final String ERRORS = "errors";

    @ExceptionHandler
    ResponseEntity<Object> invalidRequest(InvalidRequestException e, NativeWebRequest request) {
        ProblemDetail problem = ProblemDetails.create(ProblemDetails.type("validation-failed"),
                HttpStatus.BAD_REQUEST, "Validation failed", "One or more fields are invalid.", instance(request),
                requestId(request));
        problem.setProperty(ERRORS, e.errors());
        return problem(problem);
    }

    @ExceptionHandler
    ResponseEntity<Object> conversationNotFound(ConversationNotFoundException e, NativeWebRequest request) {
        return problem(ProblemDetails.create(ProblemDetails.type("conversation-not-found"), HttpStatus.NOT_FOUND,
                "Conversation not found", "This conversation does not exist.", instance(request),
                requestId(request)));
    }

    /** ADM-02: the owner decided a conversation whose reports were decided already. */
    @ExceptionHandler
    ResponseEntity<Object> noOpenReport(NoOpenReportException e, NativeWebRequest request) {
        ProblemDetail problem = ProblemDetails.create(ProblemDetails.type("no-open-report"), HttpStatus.CONFLICT,
                "No open report", "The reports of this conversation were decided already.", instance(request),
                requestId(request));
        problem.setProperty("code", "no-open-report");
        return problem(problem);
    }

    /** Type {@code listing-not-found}, {@code own-listing} or {@code listing-not-online}. */
    @ExceptionHandler
    ResponseEntity<Object> conversationRefused(ConversationRefusedException e, NativeWebRequest request) {
        ConversationRefusedException.Reason reason = e.reason();
        return problem(ProblemDetails.create(ProblemDetails.type(reason.slug()), reason.status(), reason.title(),
                reason.detail(), instance(request), requestId(request)));
    }

    /** Type {@code conversation-limit-reached} or {@code message-limit-reached}, with {@code Retry-After}. */
    @ExceptionHandler
    ResponseEntity<Object> limitReached(LimitReachedException e, NativeWebRequest request) {
        boolean conversations = e.kind() == LimitReachedException.Kind.CONVERSATIONS;
        ProblemDetail problem = ProblemDetails.create(
                ProblemDetails.type(conversations ? "conversation-limit-reached" : "message-limit-reached"),
                HttpStatus.TOO_MANY_REQUESTS, conversations ? "Conversation limit reached" : "Message limit reached",
                conversations ? "You started many conversations today. Try again later."
                        : "You sent many messages in the last hour. Try again later.",
                instance(request), requestId(request));
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(e.retryAfter().toSeconds()))
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    @ExceptionHandler
    ResponseEntity<Object> dependencyUnavailable(DependencyUnavailableException e, NativeWebRequest request) {
        return problem(ProblemDetails.forStatus(HttpStatus.SERVICE_UNAVAILABLE,
                "The listing cannot be read right now. Try again.", instance(request), requestId(request)));
    }

    /** Missing or invalid access token (resource server); the reason is never echoed, it may describe the token. */
    @ExceptionHandler
    ResponseEntity<Object> unauthenticated(AuthenticationException e, NativeWebRequest request) {
        String challenge = e instanceof InvalidBearerTokenException ? "Bearer error=\"invalid_token\"" : "Bearer";
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, challenge)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(ProblemDetails.forStatus(HttpStatus.UNAUTHORIZED, "A valid bearer token is required.",
                        instance(request), requestId(request)));
    }

    @ExceptionHandler
    ResponseEntity<Object> accessDenied(AccessDeniedException e, NativeWebRequest request) {
        return problem(ProblemDetails.forStatus(HttpStatus.FORBIDDEN, "Access to this resource is denied.",
                instance(request), requestId(request)));
    }

    @ExceptionHandler
    ResponseEntity<Object> unexpected(Exception e, NativeWebRequest request) {
        log.error("Unexpected error, requestId {}", requestId(request), e);
        return problem(ProblemDetails.forStatus(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error.",
                instance(request), requestId(request)));
    }

    /** Spring MVC errors (malformed JSON, unknown path, wrong method...) in the same format. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {
        HttpStatus status = HttpStatus.valueOf(statusCode.value());
        ProblemDetail problem = ProblemDetails.forStatus(status, status.getReasonPhrase() + ".", instance(request),
                requestId(request));
        return ResponseEntity.status(status).headers(headers).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    private static ResponseEntity<Object> problem(ProblemDetail problem) {
        return ResponseEntity.status(problem.getStatus()).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    private static URI instance(WebRequest request) {
        HttpServletRequest servletRequest = ((NativeWebRequest) request).getNativeRequest(HttpServletRequest.class);
        return servletRequest == null ? null : URI.create(servletRequest.getRequestURI());
    }

    private static String requestId(WebRequest request) {
        return request.getHeader(SouklyHeaders.REQUEST_ID);
    }
}
