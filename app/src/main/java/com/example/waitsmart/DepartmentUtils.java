package com.example.waitsmart;

public class DepartmentUtils {

    public static String getDepartmentIcon(String department) {
        if (department == null) return "";

        switch (department) {
            case "AEDT":
                return "🤝";
            case "ICT":
                return "💻";
            case "Student Finance":
                return "💰";
            case "Library":
                return "📚";
            case "Admission Office":
                return "📝";
            default:
                return "";
        }
    }

    public static int getQueueStatusColor(int waitingCount) {
        if (waitingCount <= 2) {
            return 0xFF4CAF50; // Green
        } else if (waitingCount <= 5) {
            return 0xFFFFC107; // Yellow
        } else {
            return 0xFFF44336; // Red
        }
    }

    public static String getQueueStatusColorName(int waitingCount) {
        if (waitingCount <= 2) {
            return "green";
        } else if (waitingCount <= 5) {
            return "yellow";
        } else {
            return "red";
        }
    }
}

