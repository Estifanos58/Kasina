package com.schoolproject.ChatAPP.responses;

import java.util.Collections;
import java.util.Set;

public class UserInfoResponse {
    private String id;
    private String email;
    private boolean profileSetup;
    private String firstname;
    private String lastname;
    private String image;
    private int color;
    private Set<String> blockedUsers = Collections.emptySet();
    private Set<String> mutedConversations = Collections.emptySet();

    public UserInfoResponse(String id, String email, boolean profileSetup, String firstname, String lastname, String image, int color) {
        this.id = id;
        this.email = email;
        this.profileSetup = profileSetup;
        this.firstname = firstname;
        this.lastname = lastname;
        this.image = image;
        this.color = color;
    }

    // Getters
    public String getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public boolean isProfileSetup() {
        return profileSetup;
    }

    public String getFirstname() {
        return firstname;
    }

    public String getFirstName() {
        return firstname;
    }

    public String getLastname() {
        return lastname;
    }

    public String getLastName() {
        return lastname;
    }

    public String getImage() {
        return image;
    }

    public int getColor() {
        return color;
    }

    public Set<String> getBlockedUsers() {
        return blockedUsers;
    }

    public void setBlockedUsers(Set<String> blockedUsers) {
        this.blockedUsers = blockedUsers != null ? blockedUsers : Collections.emptySet();
    }

    public Set<String> getMutedConversations() {
        return mutedConversations;
    }

    public void setMutedConversations(Set<String> mutedConversations) {
        this.mutedConversations = mutedConversations != null ? mutedConversations : Collections.emptySet();
    }
}
