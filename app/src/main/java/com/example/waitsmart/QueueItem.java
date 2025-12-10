package com.example.waitsmart.models;

public class QueueItem {
    private String studentName;
    private String studentId; // Firebase Auth UID - CRITICAL for permissions
    private String department;
    private String status; // Waiting / Served
    private Long joinTime; // Timestamp when student joined queue
    private Long servedTime; // Timestamp when student was served
    private String staffNotes; // Staff notes for this queue item
    private String chatNode; // Path of the chat node for this queue entry

    public QueueItem() {} // Required for Firebase

    public QueueItem(String studentName, String department, String status) {
        this.studentName = studentName;
        this.department = department;
        this.status = status;
        this.joinTime = System.currentTimeMillis();
    }

    public String getStudentName() { return studentName; }
    public String getStudentId() { return studentId; }
    public String getDepartment() { return department; }
    public String getStatus() { return status; }
    public Long getJoinTime() { return joinTime; }
    public Long getServedTime() { return servedTime; }
    public String getStaffNotes() { return staffNotes; }
    public String getChatNode() { return chatNode; }

    public void setStudentName(String studentName) { this.studentName = studentName; }
    public void setStudentId(String studentId) { this.studentId = studentId; }
    public void setDepartment(String department) { this.department = department; }
    public void setStatus(String status) { this.status = status; }
    public void setJoinTime(Long joinTime) { this.joinTime = joinTime; }
    public void setServedTime(Long servedTime) { this.servedTime = servedTime; }
    public void setStaffNotes(String staffNotes) { this.staffNotes = staffNotes; }
    public void setChatNode(String chatNode) { this.chatNode = chatNode; }
}
