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

public class AchievementAdapter extends RecyclerView.Adapter<AchievementAdapter.ViewHolder> {

    private final List<AchievementItem> achievementItems = new ArrayList<>();
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault());

    public void updateItems(List<AchievementItem> items) {
        achievementItems.clear();
        achievementItems.addAll(items);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_achievement, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AchievementItem item = achievementItems.get(position);
        holder.icon.setText(item.getIcon());
        holder.title.setText(item.getName());
        holder.description.setText(item.getDescription());
        holder.date.setText("Earned on " + dateFormat.format(new Date(item.getDateEarned())));
    }

    @Override
    public int getItemCount() {
        return achievementItems.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        TextView icon, title, description, date;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            icon = itemView.findViewById(R.id.achievementIcon);
            title = itemView.findViewById(R.id.achievementTitle);
            description = itemView.findViewById(R.id.achievementDescription);
            date = itemView.findViewById(R.id.achievementDate);
        }
    }

    public static class AchievementItem {
        private final String id;
        private final String name;
        private final String description;
        private final String icon;
        private final long dateEarned;

        public AchievementItem(String id, String name, String description, String icon, long dateEarned) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.icon = icon;
            this.dateEarned = dateEarned;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public String getDescription() {
            return description;
        }

        public String getIcon() {
            return icon;
        }

        public long getDateEarned() {
            return dateEarned;
        }
    }
}

