package com.schoolproject.ChatAPP.repository;

import com.schoolproject.ChatAPP.model.ConversationReadState;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ConversationReadStateRepository extends MongoRepository<ConversationReadState, String> {

    Optional<ConversationReadState> findByUserIdAndConversationKey(String userId, String conversationKey);

    List<ConversationReadState> findByUserId(String userId);

    List<ConversationReadState> findByUserIdAndConversationKeyIn(String userId, Collection<String> conversationKeys);
}
