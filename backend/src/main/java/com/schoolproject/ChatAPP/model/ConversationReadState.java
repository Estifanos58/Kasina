package com.schoolproject.ChatAPP.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document(collection = "conversation_read_states")
@CompoundIndexes({
        @CompoundIndex(
                name = "user_conversation_unique_idx",
                def = "{'userId': 1, 'conversationKey': 1}",
                unique = true
        )
})
public class ConversationReadState {

    @Id
    private String id;

    private String userId;
    private String conversationKey;
    private Instant lastReadAt;

    public ConversationReadState() {}

    public ConversationReadState(String userId, String conversationKey, Instant lastReadAt) {
        this.userId = userId;
        this.conversationKey = conversationKey;
        this.lastReadAt = lastReadAt;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getConversationKey() {
        return conversationKey;
    }

    public void setConversationKey(String conversationKey) {
        this.conversationKey = conversationKey;
    }

    public Instant getLastReadAt() {
        return lastReadAt;
    }

    public void setLastReadAt(Instant lastReadAt) {
        this.lastReadAt = lastReadAt;
    }
}
