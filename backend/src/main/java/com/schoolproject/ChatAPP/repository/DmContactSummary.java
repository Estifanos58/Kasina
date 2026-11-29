package com.schoolproject.ChatAPP.repository;

import java.time.Instant;

public class DmContactSummary {
    private String contactId;
    private Instant lastMessageTime;
    private String lastMessageId;
    private String lastMessage;
    private String lastMessageType;
    private String lastMessageFileUrl;
    private String lastMessageSender;

    public DmContactSummary() {}

    public DmContactSummary(String contactId, Instant lastMessageTime) {
        this.contactId = contactId;
        this.lastMessageTime = lastMessageTime;
    }

    public String getContactId() {
        return contactId;
    }

    public void setContactId(String contactId) {
        this.contactId = contactId;
    }

    public Instant getLastMessageTime() {
        return lastMessageTime;
    }

    public void setLastMessageTime(Instant lastMessageTime) {
        this.lastMessageTime = lastMessageTime;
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
}
