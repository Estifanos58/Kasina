package com.schoolproject.ChatAPP.controllers;

import com.schoolproject.ChatAPP.config.UserPrincipal;
import com.schoolproject.ChatAPP.model.Channel;
import com.schoolproject.ChatAPP.model.ConversationReadState;
import com.schoolproject.ChatAPP.model.Message;
import com.schoolproject.ChatAPP.repository.ChannelRepository;
import com.schoolproject.ChatAPP.repository.ConversationReadStateRepository;
import com.schoolproject.ChatAPP.repository.MessageRepository;
import com.schoolproject.ChatAPP.responses.ErrorResponse;
import com.schoolproject.ChatAPP.responses.MessagePageResponse;
import com.schoolproject.ChatAPP.responses.MessageResponseDTO;
import com.schoolproject.ChatAPP.util.MessageCursor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/messages")
@Validated
public class MessageController {

    private static final int DEFAULT_PAGE_LIMIT = 50;
    private static final int MAX_PAGE_LIMIT = 100;

    @Autowired
    private MessageRepository messageRepository;

    @Autowired(required = false)
    private ConversationReadStateRepository readStateRepository;

    @Autowired(required = false)
    private ChannelRepository channelRepository;

    @PostMapping("/get-messages")
    public ResponseEntity<?> getMessages(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody MessageRequest request,
            @RequestParam(value = "cursor", required = false) String queryCursor,
            @RequestParam(value = "limit", required = false) Integer queryLimit,
            @RequestParam(value = "paginated", required = false) Boolean queryPaginated) {

        if (principal == null || principal.getUserId() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ErrorResponse(HttpStatus.UNAUTHORIZED.value(), "Unauthorized"));
        }

        if (request == null || request.getId() == null || request.getId().trim().isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse(HttpStatus.BAD_REQUEST.value(), "Recipient user ID is required."));
        }

        String user1 = principal.getUserId();
        String user2 = request.getId().trim();

        String cursor = queryCursor != null ? queryCursor : request.getCursor();
        Integer requestedLimit = queryLimit != null ? queryLimit : request.getLimit();
        boolean returnPaginatedEnvelope = Boolean.TRUE.equals(queryPaginated)
                || Boolean.TRUE.equals(request.getPaginated())
                || (cursor != null && !cursor.isBlank())
                || requestedLimit != null;

        int limit = clampLimit(requestedLimit);
        Instant beforeTimestamp = null;
        String beforeId = null;

        if (cursor != null && !cursor.isBlank()) {
            MessageCursor parsed = MessageCursor.decode(cursor);
            beforeTimestamp = parsed.getTimestamp();
            beforeId = parsed.getId();
        }

        List<Message> fetched = messageRepository.findDirectMessagesPage(user1, user2, beforeTimestamp, beforeId, limit + 1);
        boolean hasMore = fetched.size() > limit;
        List<Message> pageEntities = hasMore ? new ArrayList<>(fetched.subList(0, limit)) : new ArrayList<>(fetched);

        // Reverse from descending DB order to chronological ascending order for chat display
        Collections.reverse(pageEntities);

        List<MessageResponseDTO> messages = pageEntities.stream()
                .map(MessageResponseDTO::fromEntity)
                .collect(Collectors.toList());

        if (returnPaginatedEnvelope) {
            String nextCursor = null;
            if (hasMore && !pageEntities.isEmpty()) {
                Message oldest = pageEntities.get(0);
                nextCursor = MessageCursor.encode(oldest.getTimestamps(), oldest.getId());
            }
            return ResponseEntity.ok(new MessagePageResponse(messages, nextCursor, hasMore));
        }

        return ResponseEntity.ok(messages);
    }

    @PostMapping("/mark-read")
    public ResponseEntity<?> markConversationRead(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody MarkReadRequest request) {
        if (principal == null || principal.getUserId() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ErrorResponse(HttpStatus.UNAUTHORIZED.value(), "Unauthorized"));
        }

        if (request == null || request.getTargetId() == null || request.getTargetId().trim().isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse(HttpStatus.BAD_REQUEST.value(), "Target ID is required."));
        }

        String chatType = request.getChatType() != null ? request.getChatType().trim() : "";
        if (!"contact".equals(chatType) && !"channel".equals(chatType)) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse(HttpStatus.BAD_REQUEST.value(), "Invalid chatType. Must be 'contact' or 'channel'."));
        }

        String userId = principal.getUserId();
        String conversationKey = chatType + ":" + request.getTargetId().trim();
        Instant now = Instant.now();

        if (readStateRepository != null) {
            Optional<ConversationReadState> existingOpt =
                    readStateRepository.findByUserIdAndConversationKey(userId, conversationKey);
            ConversationReadState state = existingOpt.orElseGet(
                    () -> new ConversationReadState(userId, conversationKey, now)
            );
            state.setLastReadAt(now);
            try {
                readStateRepository.save(state);
            } catch (DuplicateKeyException ignored) {
                readStateRepository.findByUserIdAndConversationKey(userId, conversationKey)
                        .ifPresent(existing -> {
                            existing.setLastReadAt(now);
                            readStateRepository.save(existing);
                        });
            }
        }

        return ResponseEntity.ok(Map.of(
                "conversationKey", conversationKey,
                "lastReadAt", now.toString()
        ));
    }

    @GetMapping("/shared-files")
    public ResponseEntity<?> getSharedFiles(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam("chatType") String chatType,
            @RequestParam("targetId") String targetId) {
        if (principal == null || principal.getUserId() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ErrorResponse(HttpStatus.UNAUTHORIZED.value(), "Unauthorized"));
        }

        String normalizedType = chatType != null ? chatType.trim() : "";
        String normalizedTarget = targetId != null ? targetId.trim() : "";
        if ((!"contact".equals(normalizedType) && !"channel".equals(normalizedType)) || normalizedTarget.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse(HttpStatus.BAD_REQUEST.value(), "Valid chatType and targetId are required."));
        }

        String userId = principal.getUserId();
        if ("channel".equals(normalizedType) && channelRepository != null) {
            Optional<Channel> channelOpt = channelRepository.findById(normalizedTarget);
            if (channelOpt.isEmpty()) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(new ErrorResponse(HttpStatus.NOT_FOUND.value(), "Channel not found"));
            }
            Channel channel = channelOpt.get();
            boolean isMember = (channel.getAdmin() != null && userId.equals(channel.getAdmin().getId()))
                    || (channel.getMembers() != null && channel.getMembers().stream().anyMatch(m -> m != null && userId.equals(m.getId())));
            if (!isMember) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(new ErrorResponse(HttpStatus.FORBIDDEN.value(), "You are not a member of this channel"));
            }
        }

        List<MessageResponseDTO> files = messageRepository.findSharedFiles(userId, normalizedType, normalizedTarget, 100)
                .stream()
                .map(MessageResponseDTO::fromEntity)
                .collect(Collectors.toList());

        return ResponseEntity.ok(files);
    }

    private int clampLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_PAGE_LIMIT;
        }
        return Math.max(1, Math.min(limit, MAX_PAGE_LIMIT));
    }

    public static class MessageRequest {
        private String id;
        private String cursor;
        private Integer limit;
        private Boolean paginated;

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public String getCursor() {
            return cursor;
        }

        public void setCursor(String cursor) {
            this.cursor = cursor;
        }

        public Integer getLimit() {
            return limit;
        }

        public void setLimit(Integer limit) {
            this.limit = limit;
        }

        public Boolean getPaginated() {
            return paginated;
        }

        public void setPaginated(Boolean paginated) {
            this.paginated = paginated;
        }
    }

    public static class MarkReadRequest {
        private String chatType;
        private String targetId;

        public String getChatType() {
            return chatType;
        }

        public void setChatType(String chatType) {
            this.chatType = chatType;
        }

        public String getTargetId() {
            return targetId;
        }

        public void setTargetId(String targetId) {
            this.targetId = targetId;
        }
    }
}
