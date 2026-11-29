package com.schoolproject.ChatAPP.controllers;

import com.schoolproject.ChatAPP.config.UserPrincipal;
import com.schoolproject.ChatAPP.model.Channel;
import com.schoolproject.ChatAPP.model.ConversationReadState;
import com.schoolproject.ChatAPP.model.Message;
import com.schoolproject.ChatAPP.model.User;
import com.schoolproject.ChatAPP.repository.ChannelMessageSummary;
import com.schoolproject.ChatAPP.repository.ChannelRepository;
import com.schoolproject.ChatAPP.repository.ConversationReadStateRepository;
import com.schoolproject.ChatAPP.repository.MessageRepository;
import com.schoolproject.ChatAPP.repository.UserRepository;
import com.schoolproject.ChatAPP.requests.ChannelRequest;
import com.schoolproject.ChatAPP.responses.ChannelResponseDTO;
import com.schoolproject.ChatAPP.responses.ErrorResponse;
import com.schoolproject.ChatAPP.responses.MessagePageResponse;
import com.schoolproject.ChatAPP.responses.MessageResponseDTO;
import com.schoolproject.ChatAPP.util.MessageCursor;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/channels")
@Validated
public class ChannelController {

    private static final Logger logger = LoggerFactory.getLogger(ChannelController.class);
    private static final int DEFAULT_PAGE_LIMIT = 50;
    private static final int MAX_PAGE_LIMIT = 100;

    @Autowired
    private ChannelRepository channelRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private MessageRepository messageRepository;

    @Autowired(required = false)
    private ConversationReadStateRepository readStateRepository;

    @Autowired(required = false)
    private SimpMessagingTemplate messagingTemplate;

    @PostMapping("/create-channel")
    public ResponseEntity<?> createChannel(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ChannelRequest request) {
        if (principal == null || principal.getUserId() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ErrorResponse(HttpStatus.UNAUTHORIZED.value(), "Unauthorized"));
        }

        String userId = principal.getUserId();
        Optional<User> admin = userRepository.findById(userId);
        if (admin.isEmpty()) {
            return ResponseEntity.badRequest().body(new ErrorResponse(HttpStatus.BAD_REQUEST.value(), "Admin user not found"));
        }

        // Deduplicate member IDs while preserving order
        List<String> uniqueMemberIds = new ArrayList<>(new LinkedHashSet<>(request.getMembers()));
        List<User> validMembers = userRepository.findAllById(uniqueMemberIds);
        if (validMembers.size() != uniqueMemberIds.size()) {
            return ResponseEntity.badRequest().body(new ErrorResponse(HttpStatus.BAD_REQUEST.value(), "Some members are not valid users."));
        }

        // Ensure admin is also in member list if not already
        if (validMembers.stream().noneMatch(m -> userId.equals(m.getId()))) {
            validMembers = new ArrayList<>(validMembers);
            validMembers.add(admin.get());
        }

        Channel newChannel = new Channel();
        newChannel.setName(request.getName().trim());
        newChannel.setMembers(validMembers);
        newChannel.setAdmin(admin.get());

        Channel savedChannel = channelRepository.save(newChannel);
        logger.info("Channel '{}' ({}) created by user {}", savedChannel.getName(), savedChannel.getId(), userId);

        List<User> addedOtherMembers = validMembers.stream()
                .filter(m -> m != null && m.getId() != null && !userId.equals(m.getId()))
                .collect(Collectors.toList());

        ChannelResponseDTO responseDTO = notifyChannelMembershipChange(savedChannel, admin.get(), addedOtherMembers, true);
        return ResponseEntity.status(HttpStatus.CREATED).body(responseDTO);
    }

    @PostMapping("/{channelId}/add-members")
    public ResponseEntity<?> addMembersToChannel(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String channelId,
            @RequestBody AddMembersRequest request) {
        if (principal == null || principal.getUserId() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ErrorResponse(HttpStatus.UNAUTHORIZED.value(), "Unauthorized"));
        }

        String userId = principal.getUserId();
        Optional<Channel> channelOpt = channelRepository.findById(channelId);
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

        List<String> requestedIds = request != null && request.getMembers() != null
                ? new ArrayList<>(new LinkedHashSet<>(request.getMembers()))
                : Collections.emptyList();

        if (requestedIds.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse(HttpStatus.BAD_REQUEST.value(), "At least one member ID is required."));
        }

        List<User> validUsers = userRepository.findAllById(requestedIds);
        if (validUsers.size() != requestedIds.size()) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse(HttpStatus.BAD_REQUEST.value(), "Some members are not valid users."));
        }

        List<User> existingMembers = channel.getMembers() != null
                ? new ArrayList<>(channel.getMembers())
                : new ArrayList<>();
        Set<String> existingMemberIds = existingMembers.stream()
                .filter(Objects::nonNull)
                .map(User::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        List<User> newlyAdded = new ArrayList<>();
        for (User candidate : validUsers) {
            if (candidate != null && candidate.getId() != null && !existingMemberIds.contains(candidate.getId())) {
                existingMembers.add(candidate);
                existingMemberIds.add(candidate.getId());
                newlyAdded.add(candidate);
            }
        }

        if (newlyAdded.isEmpty()) {
            return ResponseEntity.ok(ChannelResponseDTO.fromEntity(channel));
        }

        channel.setMembers(existingMembers);
        channel.setUpdatedAt(new Date());
        Channel savedChannel = channelRepository.save(channel);

        User actor = userRepository.findById(userId).orElse(null);
        ChannelResponseDTO responseDTO = notifyChannelMembershipChange(savedChannel, actor, newlyAdded, false);
        return ResponseEntity.ok(responseDTO);
    }

    @PostMapping("/{channelId}/leave")
    public ResponseEntity<?> leaveChannel(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String channelId) {
        if (principal == null || principal.getUserId() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ErrorResponse(HttpStatus.UNAUTHORIZED.value(), "Unauthorized"));
        }

        String userId = principal.getUserId();
        Optional<Channel> channelOpt = channelRepository.findById(channelId);
        if (channelOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ErrorResponse(HttpStatus.NOT_FOUND.value(), "Channel not found"));
        }

        Channel channel = channelOpt.get();
        boolean isAdmin = channel.getAdmin() != null && userId.equals(channel.getAdmin().getId());
        boolean isMember = isAdmin
                || (channel.getMembers() != null && channel.getMembers().stream().anyMatch(m -> m != null && userId.equals(m.getId())));

        if (!isMember) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new ErrorResponse(HttpStatus.FORBIDDEN.value(), "You are not a member of this channel"));
        }

        List<User> remainingMembers = channel.getMembers() != null
                ? channel.getMembers().stream()
                    .filter(m -> m != null && m.getId() != null && !userId.equals(m.getId()))
                    .collect(Collectors.toList())
                : new ArrayList<>();

        if (remainingMembers.isEmpty()) {
            channelRepository.delete(channel);
            return ResponseEntity.ok(Map.of("channelId", channelId, "left", true));
        }

        channel.setMembers(remainingMembers);
        if (isAdmin) {
            channel.setAdmin(remainingMembers.get(0));
        }
        channel.setUpdatedAt(new Date());
        Channel savedChannel = channelRepository.save(channel);

        User actor = userRepository.findById(userId).orElse(null);
        String actorName = actor != null
                ? ((actor.getFirstname() != null && !actor.getFirstname().isBlank()) ? actor.getFirstname() : actor.getEmail())
                : "Someone";

        Message savedSystemMsg = null;
        if (messageRepository != null) {
            Message sysMsg = new Message();
            sysMsg.setSender(userId);
            sysMsg.setSenderName(actorName);
            sysMsg.setChannelId(channelId);
            sysMsg.setMessageType("system");
            sysMsg.setContent(actorName + " left the channel");
            sysMsg.setTimestamps(Instant.now());
            savedSystemMsg = messageRepository.save(sysMsg);
        }

        if (messagingTemplate != null) {
            ChannelResponseDTO updatedDto = ChannelResponseDTO.fromEntity(savedChannel);
            if (savedSystemMsg != null) {
                updatedDto.setLastMessageId(savedSystemMsg.getId());
                updatedDto.setLastMessage(savedSystemMsg.getContent());
                updatedDto.setLastMessageType("system");
                updatedDto.setLastMessageSender(userId);
                updatedDto.setLastMessageSenderName(actorName);
                updatedDto.setLastMessageTime(savedSystemMsg.getTimestamps());
            }
            MessageResponseDTO sysMsgDto = savedSystemMsg != null ? MessageResponseDTO.fromEntity(savedSystemMsg) : null;
            for (User member : remainingMembers) {
                if (member != null && member.getId() != null) {
                    messagingTemplate.convertAndSendToUser(member.getId(), "/queue/channels", updatedDto);
                    if (sysMsgDto != null) {
                        messagingTemplate.convertAndSendToUser(member.getId(), "/queue/channel-messages", sysMsgDto);
                    }
                }
            }
        }

        return ResponseEntity.ok(Map.of("channelId", channelId, "left", true));
    }

    @GetMapping("/user-channels")
    public ResponseEntity<?> getUserChannels(@AuthenticationPrincipal UserPrincipal principal) {
        if (principal == null || principal.getUserId() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ErrorResponse(HttpStatus.UNAUTHORIZED.value(), "Unauthorized"));
        }

        String userId = principal.getUserId();

        // Query directly via indexed MongoDB fields rather than loading the entire channels collection
        List<Channel> userChannels = channelRepository.findByAdmin_IdOrMembers_IdOrderByUpdatedAtDesc(userId, userId);

        // Deduplicate by channel ID in case Mongo returns duplicate references
        Map<String, Channel> uniqueChannels = new LinkedHashMap<>();
        for (Channel ch : userChannels) {
            if (ch != null && ch.getId() != null) {
                uniqueChannels.putIfAbsent(ch.getId(), ch);
            }
        }

        List<String> channelIds = new ArrayList<>(uniqueChannels.keySet());
        Map<String, ChannelMessageSummary> latestByChannel = new HashMap<>();
        if (messageRepository != null && !channelIds.isEmpty()) {
            List<ChannelMessageSummary> summaries = messageRepository.findLatestChannelMessages(channelIds);
            if (summaries != null) {
                for (ChannelMessageSummary summary : summaries) {
                    if (summary != null && summary.getChannelId() != null) {
                        latestByChannel.put(summary.getChannelId(), summary);
                    }
                }
            }
        }

        Map<String, Instant> readAtByKey = loadReadStates(userId);

        List<ChannelResponseDTO> channels = uniqueChannels.values()
                .stream()
                .map(channel -> {
                    ChannelResponseDTO dto = ChannelResponseDTO.fromEntity(channel);
                    ChannelMessageSummary summary = latestByChannel.get(dto.getId());
                    if (summary != null) {
                        dto.setLastMessageId(summary.getLastMessageId());
                        dto.setLastMessageTime(summary.getLastMessageTime());
                        dto.setLastMessageType(summary.getLastMessageType());
                        dto.setLastMessageSender(summary.getLastMessageSender());
                        dto.setLastMessageSenderName(summary.getLastMessageSenderName());
                        dto.setLastMessage(formatMessagePreview(summary.getLastMessageType(), summary.getLastMessage()));
                    }
                    if (messageRepository != null) {
                        Instant lastReadAt = readAtByKey.get("channel:" + dto.getId());
                        dto.setUnreadCount(messageRepository.countUnreadChannelMessages(dto.getId(), userId, lastReadAt));
                    }
                    return dto;
                })
                .sorted((a, b) -> {
                    Instant timeA = a.getLastMessageTime() != null
                            ? a.getLastMessageTime()
                            : (a.getUpdatedAt() != null ? a.getUpdatedAt().toInstant() : Instant.EPOCH);
                    Instant timeB = b.getLastMessageTime() != null
                            ? b.getLastMessageTime()
                            : (b.getUpdatedAt() != null ? b.getUpdatedAt().toInstant() : Instant.EPOCH);
                    return timeB.compareTo(timeA);
                })
                .collect(Collectors.toList());

        return ResponseEntity.ok(channels);
    }

    @GetMapping("/get-channel-messages/{channelId}")
    public ResponseEntity<?> getChannelMessages(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String channelId,
            @RequestParam(value = "cursor", required = false) String cursor,
            @RequestParam(value = "limit", required = false) Integer requestedLimit,
            @RequestParam(value = "paginated", required = false) Boolean paginated) {

        if (principal == null || principal.getUserId() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ErrorResponse(HttpStatus.UNAUTHORIZED.value(), "Unauthorized"));
        }

        String userId = principal.getUserId();
        Optional<Channel> channelOpt = channelRepository.findById(channelId);
        if (channelOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ErrorResponse(HttpStatus.NOT_FOUND.value(), "Channel not found"));
        }

        Channel channel = channelOpt.get();

        boolean isMember = (channel.getAdmin() != null && userId.equals(channel.getAdmin().getId()))
                || (channel.getMembers() != null && channel.getMembers().stream().anyMatch(m -> m != null && userId.equals(m.getId())));

        if (!isMember) {
            logger.warn("User {} attempted unauthorized access to channel {}", userId, channelId);
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new ErrorResponse(HttpStatus.FORBIDDEN.value(), "You are not a member of this channel"));
        }

        boolean returnPaginatedEnvelope = Boolean.TRUE.equals(paginated)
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

        List<Message> fetched = messageRepository.findChannelMessagesPage(channelId, beforeTimestamp, beforeId, limit + 1);
        boolean hasMore = fetched.size() > limit;
        List<Message> pageEntities = hasMore ? new ArrayList<>(fetched.subList(0, limit)) : new ArrayList<>(fetched);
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

    private Map<String, Instant> loadReadStates(String userId) {
        if (readStateRepository == null) {
            return Collections.emptyMap();
        }
        List<ConversationReadState> states = readStateRepository.findByUserId(userId);
        if (states == null || states.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Instant> map = new HashMap<>();
        for (ConversationReadState state : states) {
            if (state != null && state.getConversationKey() != null && state.getLastReadAt() != null) {
                map.put(state.getConversationKey(), state.getLastReadAt());
            }
        }
        return map;
    }

    private String formatMessagePreview(String messageType, String content) {
        if ("file".equals(messageType)) {
            return "Sent an attachment";
        }
        return content;
    }

    private ChannelResponseDTO notifyChannelMembershipChange(
            Channel channel,
            User actor,
            List<User> addedMembers,
            boolean isNewChannel) {
        ChannelResponseDTO baseDto = ChannelResponseDTO.fromEntity(channel);
        String actorId = actor != null ? actor.getId() : null;
        String actorName = actor != null
                ? ((actor.getFirstname() != null && !actor.getFirstname().isBlank()) ? actor.getFirstname() : actor.getEmail())
                : "Someone";

        Message savedSystemMsg = null;
        if (addedMembers != null && !addedMembers.isEmpty() && messageRepository != null) {
            List<String> targetIds = addedMembers.stream()
                    .map(User::getId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
            String addedNames = addedMembers.stream()
                    .map(u -> (u.getFirstname() != null && !u.getFirstname().isBlank()) ? u.getFirstname() : u.getEmail())
                    .filter(Objects::nonNull)
                    .collect(Collectors.joining(", "));

            Message sysMsg = new Message();
            sysMsg.setSender(actorId);
            sysMsg.setSenderName(actorName);
            sysMsg.setChannelId(channel.getId());
            sysMsg.setMessageType("system");
            sysMsg.setContent(actorName + " added " + addedNames + " to this channel");
            sysMsg.setTargetUserIds(targetIds);
            sysMsg.setTimestamps(Instant.now());
            savedSystemMsg = messageRepository.save(sysMsg);

            if (savedSystemMsg != null) {
                baseDto.setLastMessageId(savedSystemMsg.getId());
                baseDto.setLastMessage(savedSystemMsg.getContent());
                baseDto.setLastMessageType("system");
                baseDto.setLastMessageSender(actorId);
                baseDto.setLastMessageSenderName(actorName);
                baseDto.setLastMessageTime(savedSystemMsg.getTimestamps());
            }
        }

        if (messagingTemplate != null) {
            Set<String> recipientIds = new LinkedHashSet<>();
            if (channel.getMembers() != null) {
                for (User member : channel.getMembers()) {
                    if (member != null && member.getId() != null) {
                        recipientIds.add(member.getId());
                    }
                }
            }
            if (channel.getAdmin() != null && channel.getAdmin().getId() != null) {
                recipientIds.add(channel.getAdmin().getId());
            }

            MessageResponseDTO sysMsgDto = savedSystemMsg != null ? MessageResponseDTO.fromEntity(savedSystemMsg) : null;

            for (String memberId : recipientIds) {
                ChannelResponseDTO memberDto = ChannelResponseDTO.fromEntity(channel);
                memberDto.setLastMessageId(baseDto.getLastMessageId());
                memberDto.setLastMessage(baseDto.getLastMessage());
                memberDto.setLastMessageType(baseDto.getLastMessageType());
                memberDto.setLastMessageSender(baseDto.getLastMessageSender());
                memberDto.setLastMessageSenderName(baseDto.getLastMessageSenderName());
                memberDto.setLastMessageTime(baseDto.getLastMessageTime());

                if (isNewChannel && actorId != null && !actorId.equals(memberId) && savedSystemMsg != null) {
                    memberDto.setUnreadCount(1);
                }

                messagingTemplate.convertAndSendToUser(memberId, "/queue/channels", memberDto);
                if (sysMsgDto != null) {
                    messagingTemplate.convertAndSendToUser(memberId, "/queue/channel-messages", sysMsgDto);
                }
            }
        }

        return baseDto;
    }

    private int clampLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_PAGE_LIMIT;
        }
        return Math.max(1, Math.min(limit, MAX_PAGE_LIMIT));
    }

    public static class AddMembersRequest {
        private List<String> members;

        public List<String> getMembers() {
            return members;
        }

        public void setMembers(List<String> members) {
            this.members = members;
        }
    }
}
