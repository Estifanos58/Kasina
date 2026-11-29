package com.schoolproject.ChatAPP.repository;

import com.schoolproject.ChatAPP.model.Message;

import java.time.Instant;
import java.util.List;

public interface MessageRepositoryCustom {

    List<Message> findDirectMessagesPage(String user1, String user2, Instant beforeTimestamp, String beforeId, int limitPlusOne);

    List<Message> findChannelMessagesPage(String channelId, Instant beforeTimestamp, String beforeId, int limitPlusOne);

    List<DmContactSummary> findRecentDmContacts(String userId, int limit);

    List<ChannelMessageSummary> findLatestChannelMessages(List<String> channelIds);

    long countUnreadDirectMessages(String userId, String contactId, Instant lastReadAt);

    long countUnreadChannelMessages(String channelId, String userId, Instant lastReadAt);

    List<Message> findSharedFiles(String userId, String chatType, String targetId, int limit);
}
