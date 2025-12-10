package com.example.waitsmart;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.waitsmart.models.ChatMessage;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ChatAdapter extends RecyclerView.Adapter<ChatAdapter.MessageViewHolder> {
    private List<ChatMessage> messages;
    private String currentUserRole;
    private SimpleDateFormat timeFormat = new SimpleDateFormat("h:mm a", Locale.getDefault());

    public ChatAdapter(List<ChatMessage> messages, String currentUserRole) {
        this.messages = messages;
        this.currentUserRole = currentUserRole != null ? currentUserRole : "student";
    }

    @Override
    public int getItemViewType(int position) {
        ChatMessage message = messages.get(position);
        // Return 0 for sent messages, 1 for received messages
        if (message == null) {
            return 1;
        }
        return currentUserRole.equalsIgnoreCase(message.getSender()) ? 0 : 1;
    }

    @NonNull
    @Override
    public MessageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        // Use different layouts for sent (right) and received (left) messages
        int layoutId = viewType == 0 ? R.layout.item_chat_message_sent : R.layout.item_chat_message_received;
        View view = LayoutInflater.from(parent.getContext()).inflate(layoutId, parent, false);
        return new MessageViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull MessageViewHolder holder, int position) {
        ChatMessage message = messages.get(position);
        if (message == null || message.getMessage() == null) {
            return;
        }

        holder.messageText.setText(message.getMessage());
        
        // Set timestamp
        if (message.getTimestamp() != null) {
            String timeStr = timeFormat.format(new Date(message.getTimestamp()));
            holder.timestampText.setText(timeStr);
        } else {
            holder.timestampText.setText("");
        }
    }

    @Override
    public int getItemCount() {
        return messages != null ? messages.size() : 0;
    }

    public void updateList(List<ChatMessage> newMessages) {
        this.messages = newMessages;
        notifyDataSetChanged();
    }

    static class MessageViewHolder extends RecyclerView.ViewHolder {
        TextView messageText;
        TextView timestampText;

        MessageViewHolder(@NonNull View itemView) {
            super(itemView);
            messageText = itemView.findViewById(R.id.messageText);
            timestampText = itemView.findViewById(R.id.timestampText);
        }
    }
}

