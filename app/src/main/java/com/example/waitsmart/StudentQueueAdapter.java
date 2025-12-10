package com.example.waitsmart.adapters;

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
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class StudentQueueAdapter extends RecyclerView.Adapter<StudentQueueAdapter.ViewHolder> {

    private List<QueueItem> queueList;
    private Map<Integer, String> queueKeyMap; // Map position to queue key
    private DatabaseReference queueRef;

    public StudentQueueAdapter(List<QueueItem> queueList) {
        this.queueList = queueList;
        this.queueKeyMap = new HashMap<>();
        this.queueRef = FirebaseDatabase.getInstance().getReference("queues");
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_queue_student, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        QueueItem item = queueList.get(position);
        holder.studentName.setText(item.getStudentName());
        holder.department.setText(item.getDepartment());
        holder.status.setText(item.getStatus());
        holder.cancelBtn.showLoading(false);
        
        // Calculate and display position
        if ("Waiting".equals(item.getStatus()) && item.getJoinTime() != null) {
            calculatePosition(item, holder);
        } else {
            holder.positionText.setVisibility(View.GONE);
        }
        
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
            setupButton(holder, queueKey);
        }
    }
    
    private void calculatePosition(QueueItem item, ViewHolder holder) {
        // Count students with earlier joinTime in the same department
        queueRef.orderByChild("department").equalTo(item.getDepartment())
                .addListenerForSingleValueEvent(new com.google.firebase.database.ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull com.google.firebase.database.DataSnapshot snapshot) {
                        int position = 1;
                        long currentJoinTime = item.getJoinTime();
                        
                        for (com.google.firebase.database.DataSnapshot ds : snapshot.getChildren()) {
                            QueueItem queueItem = ds.getValue(QueueItem.class);
                            if (queueItem != null && "Waiting".equals(queueItem.getStatus()) 
                                    && queueItem.getJoinTime() != null) {
                                if (queueItem.getJoinTime() < currentJoinTime) {
                                    position++;
                                }
                            }
                        }
                        
                        holder.positionText.setText("Position: #" + position);
                        holder.positionText.setVisibility(View.VISIBLE);
                    }

                    @Override
                    public void onCancelled(@NonNull com.google.firebase.database.DatabaseError error) {
                        holder.positionText.setVisibility(View.GONE);
                    }
                });
    }
    
    private void findQueueKey(QueueItem item, int position, ViewHolder holder) {
        queueRef.orderByChild("studentName").equalTo(item.getStudentName())
                .addListenerForSingleValueEvent(new com.google.firebase.database.ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull com.google.firebase.database.DataSnapshot snapshot) {
                        for (com.google.firebase.database.DataSnapshot ds : snapshot.getChildren()) {
                            QueueItem queueItem = ds.getValue(QueueItem.class);
                            if (queueItem != null && queueItem.getDepartment().equals(item.getDepartment()) 
                                    && queueItem.getStatus().equals(item.getStatus())) {
                                String key = ds.getKey();
                                queueKeyMap.put(position, key);
                                setupButton(holder, key);
                                break;
                            }
                        }
                    }
                    
                    @Override
                    public void onCancelled(@NonNull com.google.firebase.database.DatabaseError error) {}
                });
    }
    
    private void setupButton(ViewHolder holder, String queueKey) {
        // Cancel Queue button
        holder.cancelBtn.setOnClickListener(v -> {
            holder.cancelBtn.showLoading(true);
            
            // Get item data before removing
            QueueItem item = null;
            for (int i = 0; i < queueList.size(); i++) {
                if (queueKeyMap.get(i) != null && queueKeyMap.get(i).equals(queueKey)) {
                    item = queueList.get(i);
                    break;
                }
            }
            
            if (item != null) {
                // Make final copies for lambda
                final long leftAt = System.currentTimeMillis();
                final Long joinTime = item.getJoinTime();
                final long waitTime = (joinTime != null) ? (leftAt - joinTime) : 0;
                final String studentName = item.getStudentName();
                final String department = item.getDepartment();
                
                Map<String, Object> updates = new HashMap<>();
                updates.put("status", "Left");
                updates.put("servedTime", leftAt);

                queueRef.child(queueKey).updateChildren(updates)
                        .addOnCompleteListener(task -> {
                            if (task.isSuccessful()) {
                                createQueueHistoryEntry(studentName, department, joinTime, leftAt, waitTime, "left");
                                Toast.makeText(holder.itemView.getContext(),
                                        "Queue canceled", Toast.LENGTH_SHORT).show();
                            } else {
                                Toast.makeText(holder.itemView.getContext(),
                                        "Failed to cancel queue", Toast.LENGTH_SHORT).show();
                            }
                            holder.cancelBtn.showLoading(false);
                        });
            } else {
                Map<String, Object> updates = new HashMap<>();
                updates.put("status", "Left");
                updates.put("servedTime", System.currentTimeMillis());

                queueRef.child(queueKey).updateChildren(updates)
                        .addOnCompleteListener(task -> {
                            if (task.isSuccessful()) {
                                Toast.makeText(holder.itemView.getContext(),
                                        "Queue canceled", Toast.LENGTH_SHORT).show();
                            } else {
                                Toast.makeText(holder.itemView.getContext(),
                                        "Failed to cancel queue", Toast.LENGTH_SHORT).show();
                            }
                            holder.cancelBtn.showLoading(false);
                        });
            }
        });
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
        
        Map<String, Object> historyEntry = new HashMap<>();
        historyEntry.put("studentId", studentId);
        historyEntry.put("departmentId", departmentId);
        historyEntry.put("joinedAt", validJoinedAt);
        historyEntry.put("leftAt", validLeftAt);
        historyEntry.put("waitTime", calculatedWaitTime); // Store calculated wait time
        historyEntry.put("status", status);
        
        historyRef.child(historyKey).setValue(historyEntry);
    }

    @Override
    public int getItemCount() {
        return queueList.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        TextView studentName, department, status, positionText;
        LoadingButton cancelBtn;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            studentName = itemView.findViewById(R.id.studentName);
            department = itemView.findViewById(R.id.department);
            status = itemView.findViewById(R.id.status);
            positionText = itemView.findViewById(R.id.positionText);
            cancelBtn = itemView.findViewById(R.id.cancelBtn);
        }
    }

    // <---- Add this method to update the list dynamically --->
    public void updateList(List<QueueItem> newList) {
        queueList.clear();
        queueList.addAll(newList);
        queueKeyMap.clear();
        notifyDataSetChanged();
    }
    
    public void updateListWithKeys(Map<String, QueueItem> queueMap) {
        queueList.clear();
        queueKeyMap.clear();
        int index = 0;
        for (Map.Entry<String, QueueItem> entry : queueMap.entrySet()) {
            queueList.add(entry.getValue());
            queueKeyMap.put(index, entry.getKey());
            index++;
        }
        notifyDataSetChanged();
    }
}
