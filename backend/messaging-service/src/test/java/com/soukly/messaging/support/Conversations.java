package com.soukly.messaging.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

/** Calls of the conversations API as a member (CHAT-05 tests). Bodies are plain ASCII without quotes. */
public record Conversations(MockMvc mockMvc) {

    public ResultActions start(UUID user, UUID listingId, String body) throws Exception {
        return mockMvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"listingId\":\"" + listingId + "\",\"body\":\"" + body + "\"}"));
    }

    /** Starts a conversation and returns its id. */
    public String started(UUID user, UUID listingId, String body) throws Exception {
        return JsonPath.read(start(user, listingId, body).andReturn().getResponse().getContentAsString(),
                "$.conversation.id");
    }

    public ResultActions send(UUID user, String conversation, String body) throws Exception {
        return mockMvc.perform(post("/conversations/" + conversation + "/messages")
                .header(HttpHeaders.AUTHORIZATION, bearer(user)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"" + body + "\"}"));
    }

    public ResultActions find(UUID user, String conversation) throws Exception {
        return mockMvc.perform(get("/conversations/" + conversation).header(HttpHeaders.AUTHORIZATION, bearer(user)));
    }

    public ResultActions inbox(UUID user, String box) throws Exception {
        return mockMvc.perform(get("/conversations?box=" + box).header(HttpHeaders.AUTHORIZATION, bearer(user)));
    }

    public ResultActions unreadCount(UUID user) throws Exception {
        return mockMvc.perform(get("/conversations/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(user)));
    }

    /** {@code POST} (on) or {@code DELETE} (off) of {@code /conversations/{id}/{action}}. */
    public ResultActions toggle(UUID user, String conversation, String action, boolean on) throws Exception {
        String path = "/conversations/" + conversation + "/" + action;
        return mockMvc.perform((on ? post(path) : delete(path)).header(HttpHeaders.AUTHORIZATION, bearer(user)));
    }

    public ResultActions report(UUID user, String conversation, String json) throws Exception {
        return mockMvc.perform(post("/conversations/" + conversation + "/report")
                .header(HttpHeaders.AUTHORIZATION, bearer(user)).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String bearer(UUID user) {
        return "Bearer " + TestJwks.token(user);
    }
}
