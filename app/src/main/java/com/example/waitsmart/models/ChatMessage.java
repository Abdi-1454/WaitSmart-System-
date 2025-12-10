package com.example.waitsmart.models;

public class ChatMessage {
    private String sender; // "student" or "staff"
    private String message;
    private Long timestamp;

    public ChatMessage() {
        // Required for Firebase
    }

    public ChatMessage(String sender, String message, Long timestamp) {
        this.sender = sender;
        this.message = message;
        this.timestamp = timestamp != null ? timestamp : System.currentTimeMillis();
    }

    public String getSender() {
        return sender;
    }

    public void setSender(String sender) {
        this.sender = sender;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Long timestamp) {
        this.timestamp = timestamp;
    }
}

