package com.schoolproject.ChatAPP.repository;

import java.time.Instant;

public class ChannelMessageSummary {
    private String channelId;
    private String lastMessageId;
    private String lastMessage;
    private String lastMessageType;
    private String lastMessageFileUrl;
    private String lastMessageSender;
    private String lastMessageSenderName;
    private Instant lastMessageTime;

    public ChannelMessageSummary() {}

    public String getChannelId() {
        return channelId;
    }

    public void setChannelId(String channelId) {
        this.channelId = channelId;
    }

    public String getLastMessageId() {
        return lastMessageId;
    }

    public void setLastMessageId(String lastMessageId) {
        this.lastMessageId = lastMessageId;
    }

    public String getLastMessage() {
        return lastMessage;
    }

    public void setLastMessage(String lastMessage) {
        this.lastMessage = lastMessage;
    }

    public String getLastMessageType() {
        return lastMessageType;
    }

    public void setLastMessageType(String lastMessageType) {
        this.lastMessageType = lastMessageType;
    }

    public String getLastMessageFileUrl() {
        return lastMessageFileUrl;
    }

    public void setLastMessageFileUrl(String lastMessageFileUrl) {
        this.lastMessageFileUrl = lastMessageFileUrl;
    }

    public String getLastMessageSender() {
        return lastMessageSender;
    }

    public void setLastMessageSender(String lastMessageSender) {
        this.lastMessageSender = lastMessageSender;
    }

    public String getLastMessageSenderName() {
        return lastMessageSenderName;
    }

    public void setLastMessageSenderName(String lastMessageSenderName) {
        this.lastMessageSenderName = lastMessageSenderName;
    }

    public Instant getLastMessageTime() {
        return lastMessageTime;
    }

    public void setLastMessageTime(Instant lastMessageTime) {
        this.lastMessageTime = lastMessageTime;
    }
}
