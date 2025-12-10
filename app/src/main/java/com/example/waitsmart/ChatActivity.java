package com.example.waitsmart;

import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.waitsmart.models.ChatMessage;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.ChildEventListener;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.Query;
import com.google.firebase.database.ValueEventListener;

import android.content.Intent;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class ChatActivity extends AppCompatActivity {
    private RecyclerView chatRecyclerView;
    private EditText messageInput;
    private ImageButton sendButton;
    private TextView chatTitleText;
    private TextView availabilityMessageText;
    
    private FirebaseAuth mAuth;
    private DatabaseReference chatsRef;
    private String userId;
    private String userRole; // "student" or "staff"
    private String queueId;
    private String department;
    private String otherPartyId; // The ID of the person we're chatting with
    private String otherPartyName;
    private String chatNodeId;
    
    private ChatAdapter chatAdapter;
    private List<ChatMessage> messageList;
    private ChildEventListener messageListener;
    private Query messagesQuery;
    private boolean staffUnavailable = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chat);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("Chat");
        }

        // Get intent extras
        queueId = getIntent().getStringExtra("queueId");
        department = getIntent().getStringExtra("department");
        otherPartyId = getIntent().getStringExtra("otherPartyId");
        otherPartyName = getIntent().getStringExtra("otherPartyName");
        userRole = getIntent().getStringExtra("userRole");
        chatNodeId = getIntent().getStringExtra("chatNodeId");
        staffUnavailable = getIntent().getBooleanExtra("staffUnavailable", false);

        if (queueId == null || queueId.isEmpty()) {
            Toast.makeText(this, "Invalid queue information", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // Initialize Firebase
        mAuth = FirebaseAuth.getInstance();
        userId = mAuth.getCurrentUser() != null ? mAuth.getCurrentUser().getUid() : null;
        if (userId == null) {
            Toast.makeText(this, "Not authenticated", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // Initialize UI
        chatRecyclerView = findViewById(R.id.chatRecyclerView);
        messageInput = findViewById(R.id.messageInput);
        sendButton = findViewById(R.id.sendButton);
        chatTitleText = findViewById(R.id.chatTitleText);
        availabilityMessageText = findViewById(R.id.chatAvailabilityMessage);

        // Set chat title
        if (chatTitleText != null && otherPartyName != null) {
            chatTitleText.setText("Chat with " + otherPartyName);
        }

        // Setup RecyclerView
        messageList = new ArrayList<>();
        String adapterRole = userRole != null ? userRole : "student";
        chatAdapter = new ChatAdapter(messageList, adapterRole);
        chatRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        chatRecyclerView.setAdapter(chatAdapter);

        DatabaseReference chatsRoot = FirebaseDatabase.getInstance().getReference("chats");
        if (chatNodeId == null || chatNodeId.isEmpty()) {
            chatNodeId = queueId;
        }
        chatsRef = chatsRoot.child(chatNodeId);

        ensureChatMetadataLoaded();
        updateAvailabilityBanner();

        // Load messages
        loadMessages();

        // Send button click
        sendButton.setOnClickListener(v -> sendMessage());

        // Auto-scroll to bottom when new messages arrive
        chatAdapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override
            public void onItemRangeInserted(int positionStart, int itemCount) {
                super.onItemRangeInserted(positionStart, itemCount);
                if (messageList.size() > 0) {
                    chatRecyclerView.smoothScrollToPosition(messageList.size() - 1);
                }
            }
        });
    }

    private void loadMessages() {
        if (chatsRef == null || queueId == null || queueId.isEmpty()) {
            return;
        }

        // Remove previous listener if exists
        if (messagesQuery != null && messageListener != null) {
            messagesQuery.removeEventListener(messageListener);
        }

        // Use Firebase listener: orderByChild("timestamp")
        messagesQuery = chatsRef.orderByChild("timestamp");

        messageListener = new ChildEventListener() {
            @Override
            public void onChildAdded(@NonNull DataSnapshot snapshot, String previousChildName) {
                try {
                    if (snapshot == null || !snapshot.exists()) return;
                    
                    // Read from DB structure: sender, message, timestamp (fallback to legacy keys)
                    String senderRole = snapshot.child("sender").getValue(String.class);
                    if (senderRole == null) {
                        senderRole = snapshot.child("senderRole").getValue(String.class);
                    }
                    String text = snapshot.child("message").getValue(String.class);
                    if (text == null) {
                        text = snapshot.child("text").getValue(String.class);
                    }
                    Object timestampObj = snapshot.child("timestamp").getValue();
                    
                    if (text == null || text.trim().isEmpty()) return;
                    
                    // Convert timestamp (ServerValue.TIMESTAMP returns as Map, then resolves to Long)
                    Long timestamp = null;
                    if (timestampObj instanceof Long) {
                        timestamp = (Long) timestampObj;
                    } else if (timestampObj instanceof Map) {
                        // ServerValue.TIMESTAMP returns as Map initially, use current time
                        timestamp = System.currentTimeMillis();
                    }
                    if (timestamp == null) {
                        timestamp = System.currentTimeMillis();
                    }
                    
                    // Create ChatMessage object for adapter
                    String normalizedSender = senderRole != null ? senderRole : "system";
                    ChatMessage message = new ChatMessage(normalizedSender, text, timestamp);
                    message.setTimestamp(timestamp);
                    
                    // Add to list and update UI
                    if (messageList != null) {
                        messageList.add(message);
                        // Sort by timestamp
                        Collections.sort(messageList, (a, b) -> {
                            Long timeA = a.getTimestamp() != null ? a.getTimestamp() : 0L;
                            Long timeB = b.getTimestamp() != null ? b.getTimestamp() : 0L;
                            return Long.compare(timeA, timeB);
                        });
                        if (chatAdapter != null) {
                            chatAdapter.notifyDataSetChanged();
                        }
                        // Auto-scroll on new message
                        if (chatRecyclerView != null && messageList.size() > 0) {
                            chatRecyclerView.smoothScrollToPosition(messageList.size() - 1);
                        }
                    }
                } catch (Exception e) {
                    Log.e("ChatActivity", "Error parsing message: " + e.getMessage());
                }
            }

            @Override
            public void onChildChanged(@NonNull DataSnapshot snapshot, String previousChildName) {
                // Handle message updates if needed
            }

            @Override
            public void onChildRemoved(@NonNull DataSnapshot snapshot) {
                // Handle message removal if needed
            }

            @Override
            public void onChildMoved(@NonNull DataSnapshot snapshot, String previousChildName) {
                // Handle message moves if needed
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e("ChatActivity", "Error loading messages: " + error.getMessage());
                Toast.makeText(ChatActivity.this, "Error loading messages", Toast.LENGTH_SHORT).show();
            }
        };

        messagesQuery.addChildEventListener(messageListener);
    }

    private void sendMessage() {
        try {
            String messageText = messageInput.getText() != null ? messageInput.getText().toString().trim() : "";
            
            // Prevent sending empty messages
            if (TextUtils.isEmpty(messageText)) {
                return;
            }

            // Validate userRole
            if (userRole == null || userRole.isEmpty()) {
                userRole = "student"; // Default fallback
            }

            // Message send code - DB path: chats/{queueId}/{messageId}/
            // Structure: senderId, senderRole, receiverId, text, timestamp: ServerValue.TIMESTAMP
            String key = chatsRef != null ? chatsRef.push().getKey() : null;
            if (key == null) {
                Toast.makeText(this, "Failed to create message", Toast.LENGTH_SHORT).show();
                return;
            }
            
            Map<String, Object> m = new HashMap<>();
            m.put("sender", userRole);
            m.put("message", messageText.trim());
            m.put("timestamp", com.google.firebase.database.ServerValue.TIMESTAMP);

            // Save to Firebase: chats/{queueId}/{messageId}
            if (chatsRef != null) {
                chatsRef.child(key).setValue(m)
                        .addOnCompleteListener(task -> {
                            if (task.isSuccessful()) {
                                if (messageInput != null) {
                                    messageInput.setText(""); // Clear input
                                }
                            } else {
                                Exception e = task.getException();
                                String errorMsg = "Failed to send message";
                                if (e != null) {
                                    errorMsg += ": " + e.getMessage();
                                    Log.e("ChatActivity", "Error sending message: " + e.getMessage());
                                }
                                Toast.makeText(ChatActivity.this, errorMsg, Toast.LENGTH_SHORT).show();
                            }
                        });
            } else {
                Toast.makeText(this, "Chat reference not initialized", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Log.e("ChatActivity", "Error in sendMessage: " + e.getMessage());
            Toast.makeText(this, "Error sending message", Toast.LENGTH_SHORT).show();
        }
    }

    private void ensureChatMetadataLoaded() {
        if ((otherPartyId != null && !otherPartyId.isEmpty())
                && (otherPartyName != null && !otherPartyName.isEmpty())) {
            updateChatTitle();
            return;
        }

        if (chatsRef == null) {
            return;
        }

        DatabaseReference metaRef = chatsRef.child("_meta");

        metaRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!snapshot.exists()) {
                    updateChatTitle();
                    return;
                }
                if (otherPartyId == null || otherPartyId.isEmpty()) {
                    otherPartyId = snapshot.child("staffId").getValue(String.class);
                    if (otherPartyId == null || otherPartyId.isEmpty()) {
                        otherPartyId = buildPendingReceiverId();
                    }
                }
                if (otherPartyName == null || otherPartyName.isEmpty()) {
                    otherPartyName = snapshot.child("staffName").getValue(String.class);
                    if (otherPartyName == null || otherPartyName.isEmpty()) {
                        otherPartyName = department != null ? department + " Staff" : "Staff";
                    }
                }
                Boolean unavailable = snapshot.child("_meta").child("staffUnavailable").getValue(Boolean.class);
                if (unavailable != null) {
                    staffUnavailable = unavailable;
                } else if (otherPartyId != null && otherPartyId.startsWith("pending_")) {
                    staffUnavailable = true;
                }
                updateChatTitle();
                updateAvailabilityBanner();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e("ChatActivity", "Error loading chat metadata: " + error.getMessage());
                if (otherPartyId == null || otherPartyId.isEmpty()) {
                    otherPartyId = buildPendingReceiverId();
                }
                updateChatTitle();
                updateAvailabilityBanner();
            }
        });
    }

    private void updateChatTitle() {
        if (chatTitleText != null && otherPartyName != null && !otherPartyName.isEmpty()) {
            chatTitleText.setText("Chat with " + otherPartyName);
        }
    }

    private String buildPendingReceiverId() {
        if (department != null && !department.isEmpty()) {
            return "pending_" + department.replace(" ", "_").toLowerCase(Locale.getDefault());
        }
        return "pending_staff";
    }

    private void updateAvailabilityBanner() {
        if (availabilityMessageText == null) {
            return;
        }
        if (staffUnavailable) {
            availabilityMessageText.setVisibility(View.VISIBLE);
            availabilityMessageText.setText("Staff is currently unavailable but you can leave a message.");
        } else {
            availabilityMessageText.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Remove listener
        if (messagesQuery != null && messageListener != null) {
            messagesQuery.removeEventListener(messageListener);
        }
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}

