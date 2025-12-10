package com.example.waitsmart.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.waitsmart.R;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class QueueHistoryAdapter extends RecyclerView.Adapter<QueueHistoryAdapter.ViewHolder> {
    
    private List<QueueHistoryItem> historyList;
    
    public QueueHistoryAdapter() {
        this.historyList = new ArrayList<>();
    }
    
    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_queue_history, parent, false);
        return new ViewHolder(view);
    }
    
    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        QueueHistoryItem item = historyList.get(position);
        
        holder.departmentName.setText(item.getDepartment());
        holder.dateText.setText("Date: " + formatDate(item.getDate()));
        holder.waitTimeText.setText("Wait Time: " + formatWaitTime(item.getWaitTime()));
        
        // Set status badge
        if ("served".equalsIgnoreCase(item.getStatus())) {
            holder.statusBadge.setText("Served");
            holder.statusBadge.setBackgroundResource(R.drawable.status_served_badge);
        } else {
            holder.statusBadge.setText("Left");
            holder.statusBadge.setBackgroundResource(R.drawable.status_waiting_badge);
        }
    }
    
    @Override
    public int getItemCount() {
        return historyList.size();
    }
    
    public void updateList(List<QueueHistoryItem> newList) {
        historyList.clear();
        historyList.addAll(newList);
        notifyDataSetChanged();
    }
    
    private String formatDate(long timestamp) {
        // Validate timestamp is not in the future and is reasonable
        long currentTime = System.currentTimeMillis();
        long minTimestamp = 946684800000L; // Jan 1, 2000
        
        // Aggressively fix invalid timestamps
        if (timestamp <= 0 || timestamp < minTimestamp) {
            // Invalid or too old, use current time
            timestamp = currentTime;
        } else if (timestamp > currentTime) {
            // Future timestamp - check if it's reasonable (within 1 hour for timezone issues)
            long oneHourInFuture = currentTime + (60 * 60 * 1000);
            if (timestamp > oneHourInFuture) {
                // Too far in future, use current time
                timestamp = currentTime;
            }
        }
        
        // Final check - ensure timestamp is within reasonable bounds
        if (timestamp < minTimestamp || timestamp > currentTime + (24 * 60 * 60 * 1000)) {
            timestamp = currentTime;
        }
        
        SimpleDateFormat sdf = new SimpleDateFormat("MMM dd, yyyy 'at' HH:mm", Locale.getDefault());
        return sdf.format(new Date(timestamp));
    }
    
    private String formatWaitTime(long waitTimeMs) {
        // Validate wait time is reasonable
        if (waitTimeMs < 0) {
            waitTimeMs = 0;
        }
        
        // Don't cap at 120 minutes here - let the validation in loadQueueHistory handle it
        // This formatter just formats whatever it receives
        long minutes = waitTimeMs / 60000;
        long seconds = (waitTimeMs % 60000) / 1000;
        
        // Ensure seconds don't exceed 59
        if (seconds >= 60) {
            minutes += seconds / 60;
            seconds = seconds % 60;
        }
        
        if (minutes > 0) {
            return minutes + " min " + seconds + " sec";
        } else {
            return seconds + " sec";
        }
    }
    
    public static class ViewHolder extends RecyclerView.ViewHolder {
        TextView departmentName, dateText, waitTimeText, statusBadge;
        
        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            departmentName = itemView.findViewById(R.id.departmentName);
            dateText = itemView.findViewById(R.id.dateText);
            waitTimeText = itemView.findViewById(R.id.waitTimeText);
            statusBadge = itemView.findViewById(R.id.statusBadge);
        }
    }
    
    public static class QueueHistoryItem {
        private String department;
        private long date;
        private long waitTime;
        private String status;
        
        public QueueHistoryItem(String department, long date, long waitTime, String status) {
            this.department = department;
            this.date = date;
            this.waitTime = waitTime;
            this.status = status;
        }
        
        public String getDepartment() { return department; }
        public long getDate() { return date; }
        public long getWaitTime() { return waitTime; }
        public String getStatus() { return status; }
    }
}

