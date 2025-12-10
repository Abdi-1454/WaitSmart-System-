package com.example.waitsmart.adapters;

import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.waitsmart.R;
import com.example.waitsmart.models.QueueItem;
import com.example.waitsmart.ui.LoadingButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.Query;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.Transaction;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class StaffQueueAdapter extends RecyclerView.Adapter<StaffQueueAdapter.ViewHolder> {

    private List<QueueItem> studentQueueList;
    private Map<Integer, String> queueKeyMap; // Map position to queue key
    private DatabaseReference queuesRootRef;

    public StaffQueueAdapter(List<QueueItem> studentQueueList) {
        this.studentQueueList = studentQueueList;
        this.queueKeyMap = new HashMap<>();
        this.queuesRootRef = FirebaseDatabase.getInstance().getReference("queues");
    }

    private Query queryDepartment(String department) {
        if (department == null || department.isEmpty()) {
            return queuesRootRef;
        }
        return queuesRootRef.orderByChild("department").equalTo(department);
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_queue_staff, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        QueueItem item = studentQueueList.get(position);
        holder.studentName.setText(item.getStudentName());
        holder.department.setText(item.getDepartment());
        holder.status.setText(item.getStatus());
        holder.serveBtn.showLoading(false);
        holder.rejectBtn.showLoading(false);
        
        // Calculate and display position
        if ("Waiting".equals(item.getStatus()) && item.getJoinTime() != null) {
            calculatePosition(item, holder);
        } else {
            holder.positionText.setVisibility(View.GONE);
        }
        
        // Remove existing TextWatcher BEFORE setting text to prevent cursor issues
        removeTextWatcher(holder);
        
        // CRITICAL: Never update text if user is currently typing (has focus)
        // This prevents cursor jumping while user is typing
        boolean isUserTyping = holder.notesInput.hasFocus();
        String currentNotes = item.getStaffNotes() != null ? item.getStaffNotes() : "";
        String existingText = holder.notesInput.getText().toString();
        
        // Only set text if user is NOT typing
        if (!isUserTyping) {
            // Only update if text is actually different
            if (!currentNotes.equals(existingText)) {
                holder.notesInput.setText(currentNotes);
                // Set cursor to end after setting text
                holder.notesInput.setSelection(currentNotes.length());
            }
        }
        // If user IS typing, don't update text at all - let them finish typing
        
        holder.notesSavedIndicator.setVisibility(View.GONE);
        
        // Set status badge background based on status
        if ("Waiting".equals(item.getStatus())) {
            holder.status.setBackgroundResource(R.drawable.status_waiting_badge);
        } else if ("Served".equals(item.getStatus())) {
            holder.status.setBackgroundResource(R.drawable.status_served_badge);
        }
        
        String queueKey = queueKeyMap.get(position);
        if (queueKey == null) {
            // Try to find the key from Firebase
            findQueueKey(item, position, holder);
        } else {
            setupButtons(holder, queueKey, item);
            setupNotesInput(holder, queueKey, position, item);
            setupChatButton(holder, queueKey, item);
        }
    }
    
    private void calculatePosition(QueueItem item, ViewHolder holder) {
        // Count students with earlier joinTime in the same department with "Waiting" status
        queryDepartment(item.getDepartment())
                .addListenerForSingleValueEvent(new com.google.firebase.database.ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull com.google.firebase.database.DataSnapshot snapshot) {
                        try {
                            int position = 1;
                            int totalWaiting = 0;
                            long currentJoinTime = item.getJoinTime();
                            
                            // First pass: count total waiting students
                            for (com.google.firebase.database.DataSnapshot ds : snapshot.getChildren()) {
                                QueueItem queueItem = ds.getValue(QueueItem.class);
                                if (queueItem != null && "Waiting".equals(queueItem.getStatus())
                                        && queueItem.getJoinTime() != null) {
                                    totalWaiting++;
                                    if (queueItem.getJoinTime() < currentJoinTime) {
                                        position++;
                                    }
                                }
                            }
                            
                            // Only show position if this student is waiting
                            if ("Waiting".equals(item.getStatus()) && item.getJoinTime() != null && totalWaiting > 0) {
                                holder.positionText.setText("Position #" + position + " of " + totalWaiting);
                                holder.positionText.setVisibility(View.VISIBLE);
                            } else {
                                holder.positionText.setVisibility(View.GONE);
                            }
                        } catch (Exception e) {
                            holder.positionText.setVisibility(View.GONE);
                        }
                    }
                    
                    @Override
                    public void onCancelled(@NonNull com.google.firebase.database.DatabaseError error) {
                        holder.positionText.setVisibility(View.GONE);
                    }
                });
    }
    
    private void findQueueKey(QueueItem item, int position, ViewHolder holder) {
        queryDepartment(item.getDepartment())
                .orderByChild("studentName").equalTo(item.getStudentName())
                .addListenerForSingleValueEvent(new com.google.firebase.database.ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull com.google.firebase.database.DataSnapshot snapshot) {
                        for (com.google.firebase.database.DataSnapshot ds : snapshot.getChildren()) {
                            QueueItem queueItem = ds.getValue(QueueItem.class);
                            if (queueItem != null && queueItem.getDepartment().equals(item.getDepartment()) 
                                    && queueItem.getStatus().equals(item.getStatus())) {
                                String key = ds.getKey();
                                queueKeyMap.put(position, key);
                                setupButtons(holder, key, item);
                                setupNotesInput(holder, key, position, item);
                                setupChatButton(holder, key, item);
                                break;
                            }
                        }
                    }
                    
                    @Override
                    public void onCancelled(@NonNull com.google.firebase.database.DatabaseError error) {}
                });
    }
    
    private void setupButtons(ViewHolder holder, String queueKey, QueueItem item) {
            // Mark as Served button
        holder.serveBtn.setOnClickListener(v -> {
            holder.serveBtn.showLoading(true);
            final long servedTime = System.currentTimeMillis();
            final Long joinTime = item.getJoinTime();
            final long waitTime = (joinTime != null) ? (servedTime - joinTime) : 0;
            final String studentName = item.getStudentName();
            final String department = item.getDepartment();
            
            java.util.HashMap<String, Object> updates = new java.util.HashMap<>();
            updates.put("status", "Served");
            updates.put("servedTime", servedTime);
            
            queuesRootRef.child(queueKey).updateChildren(updates)
                    .addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            // Create queue history entry - use studentId (auth.uid) if available
                            String studentAuthId = item.getStudentId() != null ? item.getStudentId() : studentName;
                            createQueueHistoryEntry(studentAuthId, department, 
                                    joinTime, servedTime, waitTime, "served");
                            
                            // Save to reports/{department}/{todayDate}/{entryId}
                            saveReportEntry(department, studentName, joinTime, servedTime, waitTime, "served");
                            
                            // Update currentQueues counters (increment servedCount, decrement waitingCount)
                            updateCountersOnServe(department);
                            
                            Toast.makeText(holder.itemView.getContext(), 
                                    "Student marked as served", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(holder.itemView.getContext(), 
                                    "Failed to update status", Toast.LENGTH_SHORT).show();
                        }
                        holder.serveBtn.showLoading(false);
                    });
        });
        
        // Reject Student button
        holder.rejectBtn.setOnClickListener(v -> {
            holder.rejectBtn.showLoading(true);
            
            // Get item data before removing - make final for lambda
            final long leftAt = System.currentTimeMillis();
            final Long joinTime = item.getJoinTime();
            final long waitTime = (joinTime != null) ? (leftAt - joinTime) : 0;
            final String studentName = item.getStudentName();
            final String department = item.getDepartment();
            
            queuesRootRef.child(queueKey).removeValue()
                    .addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            // Create queue history entry
                            // Use studentId (auth.uid) if available, fallback to studentName
                            String studentAuthId = item.getStudentId() != null ? item.getStudentId() : studentName;
                            createQueueHistoryEntry(studentAuthId, department, joinTime, leftAt, waitTime, "left");
                            
                            // Save to reports/{department}/{todayDate}/{entryId}
                            saveReportEntry(department, studentName, joinTime, leftAt, waitTime, "rejected");
                            
                            // Update currentQueues counters (decrement waitingCount)
                            updateCountersOnLeave(department);
                            
                            Toast.makeText(holder.itemView.getContext(), 
                                    "Student rejected", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(holder.itemView.getContext(), 
                                    "Failed to reject student", Toast.LENGTH_SHORT).show();
                        }
                        holder.rejectBtn.showLoading(false);
                    });
        });
    }

    private void setupChatButton(ViewHolder holder, String queueKey, QueueItem item) {
        if (holder.chatBtn == null) return;
        
        holder.chatBtn.setOnClickListener(v -> {
            android.content.Context context = holder.itemView.getContext();
            android.content.Intent intent = new android.content.Intent(context, com.example.waitsmart.ChatActivity.class);
            intent.putExtra("queueId", queueKey);
            intent.putExtra("department", item.getDepartment());
            // Use studentId for proper Firebase routing, fallback to studentName if ID is missing
            String studentId = item.getStudentId();
            if (studentId == null || studentId.isEmpty()) {
                studentId = item.getStudentName(); // Fallback
            }
            intent.putExtra("otherPartyId", studentId);
            intent.putExtra("otherPartyName", item.getStudentName());
            intent.putExtra("userRole", "staff");
            String chatNode = item.getChatNode();
            if (chatNode == null || chatNode.isEmpty()) {
                chatNode = queueKey;
            }
            intent.putExtra("chatNodeId", chatNode);
            context.startActivity(intent);
        });
    }
    
    private void updateCountersOnServe(String department) {
        if (department == null || department.isEmpty()) return;
        try {
            com.google.firebase.database.DatabaseReference currentQueuesRef = 
                com.google.firebase.database.FirebaseDatabase.getInstance().getReference("currentQueues").child(department);
            
            currentQueuesRef.runTransaction(new com.google.firebase.database.Transaction.Handler() {
                @NonNull
                @Override
                public com.google.firebase.database.Transaction.Result doTransaction(@NonNull com.google.firebase.database.MutableData mutableData) {
                    Long currentServed = mutableData.child("servedCount").getValue(Long.class);
                    Long currentWaiting = mutableData.child("waitingCount").getValue(Long.class);
                    
                    mutableData.child("servedCount").setValue((currentServed != null ? currentServed : 0L) + 1);
                    mutableData.child("waitingCount").setValue(Math.max(0, (currentWaiting != null ? currentWaiting : 0L) - 1));
                    mutableData.child("activeQueue").setValue((currentWaiting != null ? currentWaiting : 0L) > 1);
                    
                    return com.google.firebase.database.Transaction.success(mutableData);
                }

                @Override
                public void onComplete(com.google.firebase.database.DatabaseError error, boolean committed, com.google.firebase.database.DataSnapshot currentData) {
                    if (error != null) {
                        android.util.Log.e("StaffQueueAdapter", "Error updating counters: " + error.getMessage());
                    }
                }
            });
        } catch (Exception e) {
            android.util.Log.e("StaffQueueAdapter", "Error in updateCountersOnServe: " + e.getMessage());
        }
    }
    
    private void updateCountersOnLeave(String department) {
        if (department == null || department.isEmpty()) return;
        try {
            com.google.firebase.database.DatabaseReference currentQueuesRef = 
                com.google.firebase.database.FirebaseDatabase.getInstance().getReference("currentQueues").child(department);
            
            currentQueuesRef.runTransaction(new com.google.firebase.database.Transaction.Handler() {
                @NonNull
                @Override
                public com.google.firebase.database.Transaction.Result doTransaction(@NonNull com.google.firebase.database.MutableData mutableData) {
                    Long currentWaiting = mutableData.child("waitingCount").getValue(Long.class);
                    long newWaiting = Math.max(0, (currentWaiting != null ? currentWaiting : 0L) - 1);
                    
                    mutableData.child("waitingCount").setValue(newWaiting);
                    mutableData.child("activeQueue").setValue(newWaiting > 0);
                    
                    return com.google.firebase.database.Transaction.success(mutableData);
                }

                @Override
                public void onComplete(com.google.firebase.database.DatabaseError error, boolean committed, com.google.firebase.database.DataSnapshot currentData) {
                    if (error != null) {
                        android.util.Log.e("StaffQueueAdapter", "Error updating counters: " + error.getMessage());
                    }
                }
            });
        } catch (Exception e) {
            android.util.Log.e("StaffQueueAdapter", "Error in updateCountersOnLeave: " + e.getMessage());
        }
    }

    @Override
    public int getItemCount() {
        return studentQueueList.size();
    }

    private void createQueueHistoryEntry(String studentId, String departmentId, Long joinedAt, 
                                         Long leftAt, long waitTime, String status) {
        DatabaseReference historyRef = FirebaseDatabase.getInstance().getReference("queueHistory");
        String historyKey = historyRef.push().getKey();
        
        long currentTime = System.currentTimeMillis();
        long minValidTimestamp = 946684800000L; // Jan 1, 2000
        
        // Validate and fix joinedAt - must be valid
        Long validJoinedAt = joinedAt;
        if (joinedAt == null || joinedAt <= 0 || joinedAt < minValidTimestamp || joinedAt > currentTime) {
            // If joinedAt is invalid, we can't create a proper history entry
            // Use current time as fallback, but this shouldn't happen in normal flow
            validJoinedAt = currentTime - (30 * 60 * 1000); // Assume joined 30 minutes ago
        }
        
        // Validate and fix leftAt - use current time if invalid
        Long validLeftAt = leftAt;
        if (leftAt == null || leftAt <= 0 || leftAt < minValidTimestamp) {
            validLeftAt = currentTime;
        } else if (leftAt > currentTime) {
            // If leftAt is in future, use current time
            validLeftAt = currentTime;
        }
        
        // Ensure leftAt is not before joinedAt
        if (validLeftAt < validJoinedAt) {
            validLeftAt = validJoinedAt + (1 * 60 * 1000); // At least 1 minute after join
        }
        
        // Recalculate wait time from actual timestamps (this is the source of truth)
        long calculatedWaitTime = validLeftAt - validJoinedAt;
        
        // Validate wait time is reasonable (0 to 120 minutes)
        long maxWaitTime = 120 * 60 * 1000; // 120 minutes in milliseconds
        if (calculatedWaitTime < 0) {
            calculatedWaitTime = 0;
        } else if (calculatedWaitTime > maxWaitTime) {
            // If wait time exceeds max, it might indicate an issue
            // But don't cap it here - let the display layer handle it
            // For now, just ensure it's not negative
        }
        
        // Ensure required fields: department, joinTime, servedTime, waitingDuration
        Map<String, Object> historyEntry = new HashMap<>();
        historyEntry.put("department", departmentId != null ? departmentId : "");
        historyEntry.put("joinTime", validJoinedAt);
        historyEntry.put("servedTime", validLeftAt); // servedTime is when they left (served/rejected)
        historyEntry.put("waitingDuration", calculatedWaitTime);
        historyEntry.put("status", status);
        // Keep studentId for reference but structure is queueHistory/{studentId}/{entryId}
        historyEntry.put("studentId", studentId);
        
        // Fix: Save to queueHistory/{studentId}/{entryId} structure
        if (studentId != null && !studentId.isEmpty()) {
            try {
                String perStudentKey = historyKey != null ? historyKey : String.valueOf(System.currentTimeMillis());
                historyRef.child(studentId).child(perStudentKey).setValue(historyEntry);
                // Also ensure department-level history exists for staff analytics
                saveDepartmentHistoryEntry(historyRef, departmentId, historyEntry, validLeftAt, perStudentKey);
            } catch (Exception e) {
                android.util.Log.e("StaffQueueAdapter", "Error saving history: " + e.getMessage());
            }
        } else {
            android.util.Log.e("StaffQueueAdapter", "Cannot save history: studentId is null");
        }
    }

    private void saveDepartmentHistoryEntry(DatabaseReference historyRef,
                                            String departmentId,
                                            Map<String, Object> historyEntry,
                                            Long servedAt,
                                            String historyKey) {
        if (historyRef == null || departmentId == null || departmentId.isEmpty()) {
            return;
        }

        try {
            String deptKey = sanitizeDepartmentKey(departmentId);
            if (deptKey.isEmpty()) {
                return;
            }
            DatabaseReference deptRef = historyRef.child("byDept").child(deptKey);
            // Ensure parent node exists
            deptRef.child("_meta").child("lastUpdated").setValue(com.google.firebase.database.ServerValue.TIMESTAMP);

            String entryKey = (historyKey != null && !historyKey.isEmpty())
                    ? historyKey
                    : String.valueOf(servedAt != null && servedAt > 0 ? servedAt : System.currentTimeMillis());

            Map<String, Object> deptEntry = new HashMap<>();
            deptEntry.put("studentId", historyEntry.get("studentId"));
            deptEntry.put("department", departmentId);
            deptEntry.put("joinTime", historyEntry.get("joinTime"));
            deptEntry.put("servedAt", servedAt != null ? servedAt : historyEntry.get("servedTime"));
            deptEntry.put("waitTime", historyEntry.get("waitingDuration"));
            deptEntry.put("status", historyEntry.get("status"));

            deptRef.child(entryKey).setValue(deptEntry);
        } catch (Exception e) {
            android.util.Log.e("StaffQueueAdapter", "Error saving department history: " + e.getMessage());
        }
    }

    private String sanitizeDepartmentKey(String departmentId) {
        if (departmentId == null) {
            return "";
        }
        return departmentId.trim().toLowerCase(java.util.Locale.getDefault()).replace(" ", "_");
    }

    private void saveReportEntry(String department, String studentName, Long joinTime, Long servedTime, long waitTime, String status) {
        if (department == null || department.isEmpty()) return;

        String deptKey = sanitizeDepartmentKey(department);
        if (deptKey.isEmpty()) return;

        try {
            String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(new java.util.Date());

            String staffUid = com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser() != null
                    ? com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser().getUid() : null;
            if (staffUid == null) {
                android.util.Log.e("StaffQueueAdapter", "Staff UID not available");
                return;
            }

            com.google.firebase.database.DatabaseReference deptRef = com.google.firebase.database.FirebaseDatabase.getInstance()
                    .getReference("reports")
                    .child(deptKey);

            com.google.firebase.database.DatabaseReference entryRef = deptRef
                    .child("entries")
                    .child(today)
                    .push();

            long waitSeconds = waitTime / 1000;
            if (waitSeconds < 0) {
                waitSeconds = 0;
            }

            String action = "served".equals(status) ? "served" : "rejected";

            java.util.Map<String, Object> en = new java.util.HashMap<>();
            en.put("studentId", studentName != null ? studentName : "");
            en.put("action", action);
            en.put("servedBy", staffUid);
            en.put("timestamp", com.google.firebase.database.ServerValue.TIMESTAMP);
            en.put("waitTimeSec", waitSeconds);

            entryRef.setValue(en)
                    .addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            android.util.Log.d("StaffQueueAdapter", "Report entry saved to: /reports/" + deptKey + "/entries/" + today + "/" + entryRef.getKey());
                        } else {
                            android.util.Log.e("StaffQueueAdapter", "Error saving report entry: " +
                                    (task.getException() != null ? task.getException().getMessage() : "Unknown error"));
                        }
                    });

            updateReportStats(deptRef.child("stats"), action, waitSeconds);
        } catch (Exception e) {
            android.util.Log.e("StaffQueueAdapter", "Error in saveReportEntry: " + e.getMessage());
        }
    }

    private void updateReportStats(com.google.firebase.database.DatabaseReference statsRef,
                                   String action,
                                   long waitSeconds) {
        if (statsRef == null) {
            return;
        }

        statsRef.runTransaction(new Transaction.Handler() {
            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData currentData) {
                long totalStudents = getLong(currentData, "totalStudents");
                long servedCount = getLong(currentData, "servedCount");
                long rejectedCount = getLong(currentData, "rejectedCount");
                long totalWaitTimeSec = getLong(currentData, "totalWaitTimeSec");
                long entryCount = getLong(currentData, "entryCount");

                totalStudents++;
                if ("served".equals(action)) {
                    servedCount++;
                } else {
                    rejectedCount++;
                }
                entryCount++;
                totalWaitTimeSec += Math.max(0, waitSeconds);

                long avgWaitTimeMs = entryCount > 0 ? (totalWaitTimeSec * 1000L) / entryCount : 0;

                currentData.child("totalStudents").setValue(totalStudents);
                currentData.child("servedCount").setValue(servedCount);
                currentData.child("rejectedCount").setValue(rejectedCount);
                currentData.child("totalWaitTimeSec").setValue(totalWaitTimeSec);
                currentData.child("entryCount").setValue(entryCount);
                currentData.child("avgWaitTimeMs").setValue(avgWaitTimeMs);
                currentData.child("lastUpdated").setValue(com.google.firebase.database.ServerValue.TIMESTAMP);

                return Transaction.success(currentData);
            }

            @Override
            public void onComplete(com.google.firebase.database.DatabaseError error, boolean committed, com.google.firebase.database.DataSnapshot currentData) {
                if (error != null) {
                    android.util.Log.e("StaffQueueAdapter", "Error updating report stats: " + error.getMessage());
                }
            }
        });
    }

    private long getLong(MutableData data, String key) {
        Long value = data.child(key).getValue(Long.class);
        return value != null ? value : 0L;
    }
    
    private void removeTextWatcher(ViewHolder holder) {
        // Remove all existing TextWatchers to prevent duplicates
        Object[] tagData = (Object[]) holder.notesInput.getTag();
        if (tagData != null) {
            // Cancel any pending save operations
            if (tagData[0] instanceof Runnable && tagData[1] instanceof Handler) {
                Handler handler = (Handler) tagData[1];
                handler.removeCallbacks((Runnable) tagData[0]);
            }
            // Remove TextWatcher if stored
            if (tagData.length > 2 && tagData[2] instanceof TextWatcher) {
                holder.notesInput.removeTextChangedListener((TextWatcher) tagData[2]);
            }
        }
        // Clear tagn
        holder.notesInput.setTag(null);
    }
    
    private void setupNotesInput(ViewHolder holder, String queueKey, int position, QueueItem item) {
        // Remove any existing TextWatcher first
        removeTextWatcher(holder);
        
        // Store handler and runnable in tag to avoid memory leaks
        Handler handler = new Handler(Looper.getMainLooper());
        Runnable[] saveRunnable = new Runnable[1];
        
        // Create TextWatcher and use 'this' to reference itself
        TextWatcher textWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                // Do nothing - don't modify text while typing
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                // Cancel previous save runnable
                if (saveRunnable[0] != null) {
                    handler.removeCallbacks(saveRunnable[0]);
                }
                
                // Hide saved indicator
                holder.notesSavedIndicator.setVisibility(View.GONE);
            }

            @Override
            public void afterTextChanged(Editable s) {
                // Cancel previous save runnable
                if (saveRunnable[0] != null) {
                    handler.removeCallbacks(saveRunnable[0]);
                }
                
                // Create new save runnable with 1000ms delay (1 second)
                saveRunnable[0] = () -> {
                    // Get current text at save time (may have changed since afterTextChanged was called)
                    String currentText = holder.notesInput.getText().toString().trim();
                    // Save to Firebase
                    queuesRootRef.child(queueKey).child("staffNotes").setValue(currentText)
                            .addOnCompleteListener(task -> {
                                if (task.isSuccessful()) {
                                    holder.notesSavedIndicator.setVisibility(View.VISIBLE);
                                    // Hide indicator after 2 seconds
                                    handler.postDelayed(() -> {
                                        holder.notesSavedIndicator.setVisibility(View.GONE);
                                    }, 2000);
                                }
                            });
                };
                
                // Wait 1 second after user stops typing before saving
                handler.postDelayed(saveRunnable[0], 1000);
                
                // Store runnable, handler, and TextWatcher in tag (use 'this' to reference the TextWatcher instance)
                holder.notesInput.setTag(new Object[]{saveRunnable[0], handler, this});
            }
        };
        
        // Add TextWatcher AFTER setting text
        holder.notesInput.addTextChangedListener(textWatcher);
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        TextView studentName, department, status, positionText, notesSavedIndicator;
        TextInputEditText notesInput;
        LoadingButton serveBtn, rejectBtn;
        android.widget.ImageButton chatBtn;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            studentName = itemView.findViewById(R.id.studentName);
            department = itemView.findViewById(R.id.department);
            status = itemView.findViewById(R.id.status);
            positionText = itemView.findViewById(R.id.positionText);
            notesInput = itemView.findViewById(R.id.notesInput);
            notesSavedIndicator = itemView.findViewById(R.id.notesSavedIndicator);
            serveBtn = itemView.findViewById(R.id.serveBtn);
            rejectBtn = itemView.findViewById(R.id.rejectBtn);
            chatBtn = itemView.findViewById(R.id.chatBtn);
        }
    }

    // <---- Add this method to update the list --->
    public void updateList(List<QueueItem> newList) {
        studentQueueList.clear();
        studentQueueList.addAll(newList);
        queueKeyMap.clear();
        notifyDataSetChanged();
    }
    
    public void updateListWithKeys(Map<String, QueueItem> queueMap) {
        studentQueueList.clear();
        queueKeyMap.clear();
        int index = 0;
        for (Map.Entry<String, QueueItem> entry : queueMap.entrySet()) {
            studentQueueList.add(entry.getValue());
            queueKeyMap.put(index, entry.getKey());
            index++;
        }
        notifyDataSetChanged();
    }
}
