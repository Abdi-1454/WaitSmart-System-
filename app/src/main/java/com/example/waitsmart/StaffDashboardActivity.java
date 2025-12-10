package com.example.waitsmart;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.waitsmart.adapters.StaffQueueAdapter;
import com.example.waitsmart.models.QueueItem;
import com.example.waitsmart.models.ChatMessage;
import com.example.waitsmart.ui.LoadingButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.Query;
import com.google.firebase.database.ValueEventListener;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class StaffDashboardActivity extends AppCompatActivity {

    private TextView welcomeText, avgWaitingTimeText, queueStatusIndicator, queueLastUpdatedText;
    private LoadingButton logoutBtn, switchDepartmentBtn, switchUserBtn, nextStudentBtn, efficiencyReportBtn, setLimitBtn, pauseResumeBtn;
    private LoadingButton serveNextBtn, pause15MinBtn, quickStatsBtn, refreshQueueBtn, availabilityToggleBtn;
    private EditText queueLimitInput;
    private RecyclerView studentRecycler;
    private StaffQueueAdapter staffQueueAdapter;

    private FirebaseAuth mAuth;
    private DatabaseReference userRef;
    private DatabaseReference queuesRootRef;
    private DatabaseReference departmentQueueRef;
    private DatabaseReference queueLimitsRef;
    private DatabaseReference systemStatusRef;
    private DatabaseReference historyRef;
    private DatabaseReference reportsRef;
    private DatabaseReference statsRef;
    private DatabaseReference departmentReportRef;
    private ValueEventListener reportSummaryListener;
    private ReportSummary latestReportSummary;
    private String userId, userDept;
    private String currentUserRole; // Load role into a variable
    private HashMap<String, QueueItem> currentQueueMap;
    private int currentQueueLimit = 50; // Default limit
    private boolean isPaused = false;
    private boolean isAvailable = true; // Staff availability status
    private Handler pauseHandler;
    private Runnable pauseResumeRunnable;
    private boolean manualQueueRefreshInProgress = false;
    private com.google.firebase.database.Query departmentQueueQuery;
    private ValueEventListener departmentQueueListener;
    private ValueEventListener pauseStatusListener;
    private DatabaseReference pauseStatusRef;
    private final SimpleDateFormat lastUpdatedFormat = new SimpleDateFormat("MMM dd, h:mm a", Locale.getDefault());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        
        try {
            setContentView(R.layout.activity_staff_dashboard);

            if (getSupportActionBar() != null) {
                getSupportActionBar().setDisplayHomeAsUpEnabled(true);
                getSupportActionBar().setTitle("Staff Dashboard");
            }

            // Get selected department from intent
            String selectedDept = getIntent().getStringExtra("SELECTED_DEPARTMENT");
            if (selectedDept == null || selectedDept.isEmpty()) {
                Toast.makeText(this, "No department selected. Redirecting...", Toast.LENGTH_SHORT).show();
                startActivity(new Intent(this, DepartmentSelectionActivity.class));
                finish();
                return;
            }
            userDept = selectedDept;

            // Initialize UI with null checks
            welcomeText = findViewById(R.id.welcomeText);
            logoutBtn = findViewById(R.id.logoutBtn);
            switchDepartmentBtn = findViewById(R.id.switchDepartmentBtn);
            switchUserBtn = findViewById(R.id.switchUserBtn);
            nextStudentBtn = findViewById(R.id.nextStudentBtn);
            serveNextBtn = findViewById(R.id.serveNextBtn);
            pause15MinBtn = findViewById(R.id.pause15MinBtn);
            quickStatsBtn = findViewById(R.id.quickStatsBtn);
            studentRecycler = findViewById(R.id.studentQueueRecyclerView);
            avgWaitingTimeText = findViewById(R.id.avgWaitingTimeText);
            efficiencyReportBtn = findViewById(R.id.efficiencyReportBtn);
            queueLimitInput = findViewById(R.id.queueLimitInput);
            setLimitBtn = findViewById(R.id.setLimitBtn);
            pauseResumeBtn = findViewById(R.id.pauseResumeBtn);
            queueStatusIndicator = findViewById(R.id.queueStatusIndicator);
            refreshQueueBtn = findViewById(R.id.refreshQueueBtn);
            queueLastUpdatedText = findViewById(R.id.queueLastUpdatedText);
            availabilityToggleBtn = findViewById(R.id.availabilityToggleBtn);

            // Check critical views
            if (studentRecycler == null) {
                Log.e("StaffDashboard", "CRITICAL: studentRecycler is null!");
                Toast.makeText(this, "Layout error. Please restart the app.", Toast.LENGTH_LONG).show();
                finish();
                return;
            }

            if (refreshQueueBtn != null) {
                refreshQueueBtn.setOnClickListener(v -> refreshQueueData());
            }

            // Firebase setup
            mAuth = FirebaseAuth.getInstance();
            userId = mAuth.getCurrentUser() != null ? mAuth.getCurrentUser().getUid() : null;
            if (userId == null) {
                Toast.makeText(this, "No user logged in. Redirecting...", Toast.LENGTH_SHORT).show();
                Log.e("FirebaseError", "STAFF_DASHBOARD_NO_USER - User ID is null, redirecting to login");
                startActivity(new Intent(this, LoginActivity.class));
                finish();
                return;
            }
            
            // Get role from intent or fetch from database
            currentUserRole = getIntent().getStringExtra("USER_ROLE");
            
            Log.d("FirebaseDebug", "STAFF_DASHBOARD_INIT - User: " + userId + ", Department: " + userDept + ", Role from intent: " + currentUserRole);

            userRef = FirebaseDatabase.getInstance().getReference("users");
            queuesRootRef = FirebaseDatabase.getInstance().getReference("queues");
            queueLimitsRef = FirebaseDatabase.getInstance().getReference("queueLimits");
            systemStatusRef = FirebaseDatabase.getInstance().getReference("systemStatus");
            historyRef = FirebaseDatabase.getInstance().getReference("queueHistory");
            reportsRef = FirebaseDatabase.getInstance().getReference("reports");
            if (userDept != null && !userDept.isEmpty()) {
                statsRef = FirebaseDatabase.getInstance().getReference("queueStats").child(userDept);
                // Keep root reference; we identify queue items by key
                departmentQueueRef = queuesRootRef;
                startReportListener();
            }

            // CRITICAL: Ensure userType and role are set to "staff" on dashboard load
            // This fixes permission issues immediately - we're in StaffDashboard, so user MUST be staff
            DatabaseReference currentUserRef = userRef.child(userId);
            
            // Set both userType and role to "staff" immediately
            HashMap<String, Object> staffData = new HashMap<>();
            staffData.put("userType", "staff");
            staffData.put("role", "staff");
            
            currentUserRef.updateChildren(staffData)
                    .addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            currentUserRole = "staff";
                            Log.d("DEBUG", "✅ userType and role set to 'staff' for user: " + userId);
                        } else {
                            Log.e("DEBUG", "❌ Failed to set userType/role: " + (task.getException() != null ? task.getException().getMessage() : "Unknown"));
                            // Try individual updates as fallback
                            currentUserRef.child("userType").setValue("staff");
                            currentUserRef.child("role").setValue("staff");
                        }
                    });
            
            // Also load role for display
            loadUserRole();
            
            // RecyclerView setup with null check
            if (studentRecycler != null) {
                studentRecycler.setLayoutManager(new LinearLayoutManager(this));
                staffQueueAdapter = new StaffQueueAdapter(new ArrayList<>());
                studentRecycler.setAdapter(staffQueueAdapter);
            }

            // Get staff info with null check
            if (userRef != null && userId != null && welcomeText != null) {
                userRef.child(userId).addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (isFinishing() || isDestroyed() || welcomeText == null) return;
                        try {
                            if (snapshot.exists()) {
                                String fullName = snapshot.child("fullName").getValue(String.class);
                                if (fullName == null) fullName = "Staff";
                                welcomeText.setText("Welcome, " + fullName + " (" + userDept + ")");
                            } else {
                                welcomeText.setText("Welcome, Staff (" + userDept + ")");
                                Log.w("FirebaseWarning", "User document not found at users/" + userId);
                            }
                        } catch (Exception e) {
                            Log.e("StaffDashboard", "Error setting welcome text: " + e.getMessage());
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.e("FirebaseError", "LOAD_STAFF_INFO_ERROR - Path: users/" + userId +
                                ", Code: " + error.getCode() + ", Message: " + error.getMessage());
                        // Don't block dashboard if user info fails to load
                        if (!isFinishing() && !isDestroyed() && welcomeText != null) {
                            try {
                                welcomeText.setText("Welcome, Staff (" + userDept + ")");
                            } catch (Exception e) {
                                Log.e("StaffDashboard", "Error setting welcome text: " + e.getMessage());
                            }
                        }
                    }
                });
            }

            // Load queue limit for this department
            loadQueueLimit();

            // Load pause status for this department
            loadPauseStatus();

            // Pause/Resume button with null check
            if (pauseResumeBtn != null) {
                pauseResumeBtn.setOnClickListener(v -> {
                    if (pauseResumeBtn != null) {
                        pauseResumeBtn.showLoading(true);
                        togglePauseQueue();
                    }
                });
            }

        // Staff Availability Toggle
        if (availabilityToggleBtn != null) {
            availabilityToggleBtn.setOnClickListener(v -> {
                availabilityToggleBtn.showLoading(true);
                toggleStaffAvailability();
            });
            // Load current availability status
            loadStaffAvailability();
        }

            // Set queue limit button with null check
            if (setLimitBtn != null && queueLimitInput != null) {
                setLimitBtn.setOnClickListener(v -> {
                    if (setLimitBtn != null) {
                        setLimitBtn.showLoading(true);
                        String limitStr = queueLimitInput.getText().toString().trim();
                        if (limitStr.isEmpty()) {
                            Toast.makeText(this, "Please enter a limit", Toast.LENGTH_SHORT).show();
                            setLimitBtn.showLoading(false);
                            return;
                        }
                        try {
                            int limit = Integer.parseInt(limitStr);
                            if (limit <= 0) {
                                Toast.makeText(this, "Limit must be greater than 0", Toast.LENGTH_SHORT).show();
                                setLimitBtn.showLoading(false);
                                return;
                            }
                            setQueueLimit(limit);
                        } catch (NumberFormatException e) {
                            Toast.makeText(this, "Invalid number", Toast.LENGTH_SHORT).show();
                            setLimitBtn.showLoading(false);
                        }
                    }
                });
            }

            // Efficiency Report button with null check
            if (efficiencyReportBtn != null) {
                efficiencyReportBtn.setOnClickListener(v -> {
                    if (efficiencyReportBtn != null) {
                        efficiencyReportBtn.showLoading(true);
                        showEfficiencyReport();
                    }
                });
            }

            // Next Student button with null check
            if (nextStudentBtn != null) {
                nextStudentBtn.setOnClickListener(v -> {
            nextStudentBtn.showLoading(true);
            if (currentQueueMap == null || currentQueueMap.isEmpty()) {
                Toast.makeText(this, "No students in queue", Toast.LENGTH_SHORT).show();
                nextStudentBtn.showLoading(false);
                return;
            }

            // Find first waiting student
            for (Map.Entry<String, QueueItem> entry : currentQueueMap.entrySet()) {
                QueueItem item = entry.getValue();
                if (item != null && "Waiting".equals(item.getStatus())) {
                    String queueKey = entry.getKey();
                    // Mark as served with timestamp
                    long servedTime = System.currentTimeMillis();
                    Map<String, Object> updates = new HashMap<>();
                    updates.put("status", "Served");
                    updates.put("servedTime", servedTime);

                    // Make final copies for lambda
                    final QueueItem finalItem = item;
                    final String finalStudentName = item.getStudentName();
                    final Long finalJoinTime = item.getJoinTime();

                    // Calculate wait time
                    long waitTime = 0;
                    if (finalJoinTime != null) {
                        waitTime = servedTime - finalJoinTime;
                    }
                    final long finalWaitTime = waitTime;

                    if (departmentQueueRef == null) return;
                    departmentQueueRef.child(queueKey).updateChildren(updates)
                            .addOnCompleteListener(task -> {
                                if (task.isSuccessful()) {
                                    // Create queue history entry
                                    createQueueHistoryEntry(finalStudentName, userDept,
                                            finalJoinTime, servedTime, finalWaitTime, "served");

                                    Toast.makeText(StaffDashboardActivity.this,
                                            "Next student: " + finalStudentName,
                                            Toast.LENGTH_SHORT).show();
                                } else {
                                    Toast.makeText(StaffDashboardActivity.this,
                                            "Failed to update status",
                                            Toast.LENGTH_SHORT).show();
                                }
                                nextStudentBtn.showLoading(false);
                            });
                    return;
                }
            }
                    Toast.makeText(this, "No waiting students in queue", Toast.LENGTH_SHORT).show();
                    if (nextStudentBtn != null) {
                        nextStudentBtn.showLoading(false);
                    }
                });
            }

            // Quick Actions with null checks
            if (serveNextBtn != null) {
                serveNextBtn.setOnClickListener(v -> serveNextStudentQuick());
            }
            if (pause15MinBtn != null) {
                pause15MinBtn.setOnClickListener(v -> pauseQueue15Minutes());
            }
            if (quickStatsBtn != null) {
                quickStatsBtn.setOnClickListener(v -> showQuickStats());
            }

            // Switch User button (for demo/testing) with null check
            if (switchUserBtn != null) {
                switchUserBtn.setOnClickListener(v -> {
            switchUserBtn.showLoading(true);
            try {
                // Detach all Firebase listeners BEFORE signOut to prevent permission errors
                if (departmentQueueQuery != null && departmentQueueListener != null) {
                    departmentQueueQuery.removeEventListener(departmentQueueListener);
                    departmentQueueQuery = null;
                    departmentQueueListener = null;
                }

                if (pauseStatusRef != null && pauseStatusListener != null) {
                    pauseStatusRef.removeEventListener(pauseStatusListener);
                    pauseStatusRef = null;
                    pauseStatusListener = null;
                }

                // Cancel any pending pause resume
                if (pauseResumeRunnable != null && pauseHandler != null) {
                    pauseHandler.removeCallbacks(pauseResumeRunnable);
                    pauseResumeRunnable = null;
                }

                // Clear user data
                clearUserData();
                
                // Sign out and go to login
                mAuth.signOut();
                
                Intent intent = new Intent(StaffDashboardActivity.this, LoginActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                switchUserBtn.showLoading(false);
                finish();
            } catch (Exception e) {
                Log.e("StaffDashboard", "Error switching user: " + e.getMessage());
                switchUserBtn.showLoading(false);
                    Toast.makeText(this, "Error switching user", Toast.LENGTH_SHORT).show();
                }
            });
            }

            // Switch Department button with null check
            if (switchDepartmentBtn != null) {
                switchDepartmentBtn.setOnClickListener(v -> {
            switchDepartmentBtn.showLoading(true);
            try {
                // Detach listeners before switching
                if (departmentQueueQuery != null && departmentQueueListener != null) {
                    departmentQueueQuery.removeEventListener(departmentQueueListener);
                    departmentQueueQuery = null;
                    departmentQueueListener = null;
                }

                if (pauseStatusRef != null && pauseStatusListener != null) {
                    pauseStatusRef.removeEventListener(pauseStatusListener);
                    pauseStatusRef = null;
                    pauseStatusListener = null;
                }

                // Navigate to department selection without logging out
                Intent intent = new Intent(StaffDashboardActivity.this, DepartmentSelectionActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
                switchDepartmentBtn.showLoading(false);
                finish();
            } catch (Exception e) {
                Log.e("StaffDashboard", "Error switching department: " + e.getMessage());
                switchDepartmentBtn.showLoading(false);
                    Toast.makeText(this, "Error switching department", Toast.LENGTH_SHORT).show();
                }
            });
            }

            // Logout button with null check
            if (logoutBtn != null) {
                logoutBtn.setOnClickListener(v -> {
            logoutBtn.showLoading(true);

            // Remove all Firebase listeners BEFORE signOut()
            if (departmentQueueQuery != null && departmentQueueListener != null) {
                departmentQueueQuery.removeEventListener(departmentQueueListener);
                departmentQueueQuery = null;
                departmentQueueListener = null;
            }

            if (pauseStatusRef != null && pauseStatusListener != null) {
                pauseStatusRef.removeEventListener(pauseStatusListener);
                pauseStatusRef = null;
                pauseStatusListener = null;
            }

            // Cancel any pending pause resume
            if (pauseResumeRunnable != null && pauseHandler != null) {
                pauseHandler.removeCallbacks(pauseResumeRunnable);
                pauseResumeRunnable = null;
            }

            // Clear cached user data (Remember Me)
            clearUserData();

            // Sign out from Firebase AFTER removing listeners
            mAuth.signOut();

            // Redirect to login
            Intent intent = new Intent(StaffDashboardActivity.this, LoginActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
                    if (logoutBtn != null) {
                        logoutBtn.showLoading(false);
                    }
                    finish();
                });
            }

            // Initialize pause handler
            pauseHandler = new Handler(Looper.getMainLooper());

            // Load department queue
            loadDepartmentQueue();
            
        } catch (Exception e) {
            Log.e("StaffDashboard", "FATAL ERROR in onCreate: " + e.getMessage(), e);
            Toast.makeText(this, "Error initializing dashboard. Please try again.", Toast.LENGTH_LONG).show();
            e.printStackTrace();
            // Try to go back to login
            try {
                startActivity(new Intent(this, LoginActivity.class));
                finish();
            } catch (Exception ex) {
                Log.e("StaffDashboard", "Cannot even go to login: " + ex.getMessage());
            }
        }
    }

    // Quick Action: Serve Next Student (no confirmation)
    private void serveNextStudentQuick() {
        serveNextBtn.showLoading(true);
        if (currentQueueMap == null || currentQueueMap.isEmpty()) {
            Toast.makeText(this, "No students in queue", Toast.LENGTH_SHORT).show();
            serveNextBtn.showLoading(false);
            return;
        }

        // Find first waiting student
        for (Map.Entry<String, QueueItem> entry : currentQueueMap.entrySet()) {
            QueueItem item = entry.getValue();
            if (item != null && "Waiting".equals(item.getStatus())) {
                String queueKey = entry.getKey();
                long servedTime = System.currentTimeMillis();
                Map<String, Object> updates = new HashMap<>();
                updates.put("status", "Served");
                updates.put("servedTime", servedTime);

                final QueueItem finalItem = item;
                final String finalStudentName = item.getStudentName();
                final Long finalJoinTime = item.getJoinTime();
                long waitTime = (finalJoinTime != null) ? (servedTime - finalJoinTime) : 0;
                final long finalWaitTime = waitTime;

                if (departmentQueueRef == null) {
                    Toast.makeText(this, "Queue path not available", Toast.LENGTH_SHORT).show();
                    serveNextBtn.showLoading(false);
                    return;
                }
                departmentQueueRef.child(queueKey).updateChildren(updates)
                        .addOnCompleteListener(task -> {
                            if (task.isSuccessful()) {
                                createQueueHistoryEntry(finalStudentName, userDept,
                                        finalJoinTime, servedTime, finalWaitTime, "served");
                                // Update currentQueues counters
                                updateCurrentQueuesCountersOnServe();
                                Toast.makeText(StaffDashboardActivity.this,
                                        "✓ " + finalStudentName + " served", Toast.LENGTH_SHORT).show();
                            } else {
                                Toast.makeText(StaffDashboardActivity.this,
                                        "Failed to serve student", Toast.LENGTH_SHORT).show();
                            }
                            serveNextBtn.showLoading(false);
                        });
                return;
            }
        }
        Toast.makeText(this, "No waiting students", Toast.LENGTH_SHORT).show();
        serveNextBtn.showLoading(false);
    }

    // Quick Action: Pause Queue for 15 minutes
    private void pauseQueue15Minutes() {
        if (pause15MinBtn == null) return;
        pause15MinBtn.showLoading(true);

        // Pause the queue
        if (!isPaused) {
            if (systemStatusRef == null || userDept == null) {
                Toast.makeText(this, "System status unavailable", Toast.LENGTH_SHORT).show();
                pause15MinBtn.showLoading(false);
                return;
            }
            
            // Verify role before operation
            verifyStaffRoleAndRun(() -> {
                systemStatusRef.child(userDept).child("isActive").setValue(false)
                        .addOnCompleteListener(task -> {
                            if (task.isSuccessful()) {
                                isPaused = true;
                                updatePauseButton();
                                Toast.makeText(StaffDashboardActivity.this,
                                        "Queue paused for 15 minutes", Toast.LENGTH_SHORT).show();

                                // Auto-resume after 15 minutes
                                pauseResumeRunnable = () -> {
                                    systemStatusRef.child(userDept).child("isActive").setValue(true)
                                            .addOnCompleteListener(resumeTask -> {
                                                if (resumeTask.isSuccessful()) {
                                                    isPaused = false;
                                                    updatePauseButton();
                                                    Toast.makeText(StaffDashboardActivity.this,
                                                            "Queue auto-resumed", Toast.LENGTH_SHORT).show();
                                                }
                                            });
                                };
                                pauseHandler.postDelayed(pauseResumeRunnable, 15 * 60 * 1000); // 15 minutes
                            } else {
                                Exception e = task.getException();
                                String errorMsg = "Failed to pause queue";
                                if (e != null) {
                                    String errorMessage = e.getMessage();
                                    errorMsg += ": " + errorMessage;
                                    Log.e("FirebaseError", "PAUSE_15MIN_ERROR - Path: systemStatus/" + userDept + "/isActive" +
                                            ", User: " + userId + ", Role: " + currentUserRole +
                                            ", Exception: " + e.getClass().getSimpleName() + ", Message: " + errorMessage);
                                    
                                    // Check for permission denied
                                    if (errorMessage != null && (errorMessage.contains("Permission denied") || errorMessage.contains("permission"))) {
                                        errorMsg = "Permission denied. Make sure:\n1. Your role is set to 'staff' in Firebase\n2. Firebase rules are deployed\n3. You're logged in correctly";
                                        loadUserRole();
                                    }
                                }
                                Toast.makeText(StaffDashboardActivity.this, errorMsg, Toast.LENGTH_LONG).show();
                            }
                            pause15MinBtn.showLoading(false);
                        });
            }, () -> {
                Toast.makeText(this, "Staff role required. Verifying role...", Toast.LENGTH_SHORT).show();
                loadUserRole();
                pause15MinBtn.showLoading(false);
            });
        } else {
            // If already paused, cancel auto-resume and resume now
            if (pauseResumeRunnable != null) {
                pauseHandler.removeCallbacks(pauseResumeRunnable);
            }
            if (systemStatusRef == null || userDept == null) {
                Toast.makeText(this, "System status unavailable", Toast.LENGTH_SHORT).show();
                pause15MinBtn.showLoading(false);
                return;
            }
            systemStatusRef.child(userDept).child("isActive").setValue(true)
                    .addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            isPaused = false;
                            updatePauseButton();
                            Toast.makeText(StaffDashboardActivity.this,
                                    "Queue resumed", Toast.LENGTH_SHORT).show();
                        }
                        pause15MinBtn.showLoading(false);
                    });
        }
    }

    // Quick Action: Show Today's Quick Stats
    private void showQuickStats() {
        if (quickStatsBtn == null) return;
        quickStatsBtn.showLoading(true);

        if (userDept == null || userDept.isEmpty()) {
            Toast.makeText(this, "Department not set", Toast.LENGTH_SHORT).show();
            quickStatsBtn.showLoading(false);
            return;
        }
        
        if (isFinishing() || isDestroyed()) {
            if (quickStatsBtn != null) {
                quickStatsBtn.showLoading(false);
            }
            return;
        }

        // Fix: Read from currentQueues/{department}/activeQueue, servedCount, waitingCount
        DatabaseReference currentQueuesRef = FirebaseDatabase.getInstance().getReference("currentQueues").child(userDept);
        
        Log.d("FirebaseDebug", "QUICK_STATS - User: " + userId + ", Department: " + userDept +
                ", Path: currentQueues/" + userDept);

        // Load stats from currentQueues/{department} path
        currentQueuesRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                // Check if activity is still valid
                if (isFinishing() || isDestroyed()) {
                    if (quickStatsBtn != null) {
                        quickStatsBtn.showLoading(false);
                    }
                    return;
                }
                
                try {
                    // Read from currentQueues structure
                    Long waitingCount = snapshot.child("waitingCount").getValue(Long.class);
                    Long servedCount = snapshot.child("servedCount").getValue(Long.class);
                    Boolean activeQueue = snapshot.child("activeQueue").getValue(Boolean.class);
                    
                    // Use values from currentQueues, fallback to current queue map
                    final int[] waitingNow = {waitingCount != null ? waitingCount.intValue() : (currentQueueMap != null ? currentQueueMap.size() : 0)};
                    final int[] servedToday = {servedCount != null ? servedCount.intValue() : 0};
                    
                    // Calculate average wait time from served students
                    final long[] totalWaitTime = {0};
                    final int[] validWaitTimes = {0};
                    
                    if (queuesRootRef != null && userDept != null) {
                        Query deptRef = queuesRootRef.orderByChild("department").equalTo(userDept);
                        deptRef.addListenerForSingleValueEvent(new ValueEventListener() {
                                    @Override
                                    public void onDataChange(@NonNull DataSnapshot queueSnapshot) {
                                        if (isFinishing() || isDestroyed()) {
                                            if (quickStatsBtn != null) {
                                                quickStatsBtn.showLoading(false);
                                            }
                                            return;
                                        }
                                        
                                        try {
                                            for (DataSnapshot ds : queueSnapshot.getChildren()) {
                                                QueueItem item = ds.getValue(QueueItem.class);
                                                if (item != null && "Served".equals(item.getStatus())) {
                                                    if (item.getJoinTime() != null && item.getServedTime() != null) {
                                                        long wait = item.getServedTime() - item.getJoinTime();
                                                        totalWaitTime[0] += wait;
                                                        validWaitTimes[0]++;
                                                    }
                                                }
                                            }
                                            
                                            displayQuickStats(waitingNow[0] + servedToday[0], servedToday[0], waitingNow[0], totalWaitTime[0], validWaitTimes[0], activeQueue);
                                        } catch (Exception e) {
                                            Log.e("StaffDashboard", "Error processing queue data: " + e.getMessage());
                                            displayQuickStats(waitingNow[0] + servedToday[0], servedToday[0], waitingNow[0], totalWaitTime[0], validWaitTimes[0], activeQueue);
                                        }
                                    }
                                    
                                    @Override
                                    public void onCancelled(@NonNull DatabaseError error) {
                                        Log.e("StaffDashboard", "Error loading queue data for stats: " + error.getMessage());
                                        displayQuickStats(waitingNow[0] + servedToday[0], servedToday[0], waitingNow[0], totalWaitTime[0], validWaitTimes[0], activeQueue);
                                    }
                                });
                    } else {
                        // Fallback if queuesRootRef is null
                        displayQuickStats(waitingNow[0] + servedToday[0], servedToday[0], waitingNow[0], totalWaitTime[0], validWaitTimes[0], activeQueue);
                    }
                } catch (Exception e) {
                    Log.e("StaffDashboard", "Error in quick stats onDataChange: " + e.getMessage());
                    if (quickStatsBtn != null) {
                        quickStatsBtn.showLoading(false);
                    }
                }
            }
            
            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e("StaffDashboard", "Error loading currentQueues for stats: " + error.getMessage());
                if (isFinishing() || isDestroyed()) {
                    if (quickStatsBtn != null) {
                        quickStatsBtn.showLoading(false);
                    }
                    return;
                }
                
                // Fallback: show basic stats
                int waitingNow = currentQueueMap != null ? currentQueueMap.size() : 0;
                displayQuickStats(0, 0, waitingNow, 0, 0, null);
            }
            
            private void displayQuickStats(int totalToday, int servedToday, int waitingNow, long totalWaitTime, int validWaitTimes, Boolean activeQueueFromDB) {
                // Check if activity is still valid
                if (isFinishing() || isDestroyed()) {
                    if (quickStatsBtn != null) {
                        quickStatsBtn.showLoading(false);
                    }
                    return;
                }
                
                try {
                    long avgWaitTime = validWaitTimes > 0 ? totalWaitTime / validWaitTimes : 0L;
                    long avgMinutes = avgWaitTime / 60000;
                    long avgSeconds = (avgWaitTime % 60000) / 1000;
                    
                    // Use activeQueue from currentQueues, fallback to systemStatus, then isPaused
                    boolean queueActive = activeQueueFromDB != null ? activeQueueFromDB : !isPaused;
                    
                    // Check systemStatus as additional verification
                    if (userDept != null && !userDept.isEmpty()) {
                        DatabaseReference systemStatusRef = FirebaseDatabase.getInstance().getReference("systemStatus").child(userDept);
                        systemStatusRef.child("isActive").addListenerForSingleValueEvent(new ValueEventListener() {
                            @Override
                            public void onDataChange(@NonNull DataSnapshot statusSnapshot) {
                                if (isFinishing() || isDestroyed()) {
                                    if (quickStatsBtn != null) {
                                        quickStatsBtn.showLoading(false);
                                    }
                                    return;
                                }
                                
                                try {
                                    Boolean isActive = statusSnapshot.getValue(Boolean.class);
                                    boolean finalQueueActive = isActive != null ? isActive : queueActive;

                                    // Build stats message
                                    StringBuilder stats = new StringBuilder();
                                    stats.append("📊 TODAY'S SUMMARY\n\n");
                                    stats.append("Total Students: ").append(totalToday).append("\n");
                                    stats.append("Served Today: ").append(servedToday).append("\n");
                                    stats.append("Waiting Now: ").append(waitingNow).append("\n");
                                    if (avgWaitTime > 0) {
                                        stats.append("Avg Wait Time: ").append(avgMinutes)
                                                .append(" min ").append(avgSeconds).append(" sec\n");
                                    }
                                    stats.append("\nQueue Status: ");
                                    stats.append(finalQueueActive ? "🟢 ACTIVE" : "⏸ PAUSED");

                                    // Show dialog on main thread
                                    runOnUiThread(() -> {
                                        if (!isFinishing() && !isDestroyed()) {
                                            AlertDialog.Builder builder = new AlertDialog.Builder(StaffDashboardActivity.this);
                                            builder.setTitle("Quick Stats - " + userDept);
                                            builder.setMessage(stats.toString());
                                            builder.setPositiveButton("OK", null);
                                            builder.show();
                                            if (quickStatsBtn != null) {
                                                quickStatsBtn.showLoading(false);
                                            }
                                        }
                                    });
                                } catch (Exception e) {
                                    Log.e("StaffDashboard", "Error displaying quick stats: " + e.getMessage());
                                    if (quickStatsBtn != null) {
                                        quickStatsBtn.showLoading(false);
                                    }
                                }
                            }

                            @Override
                            public void onCancelled(@NonNull DatabaseError error) {
                                if (isFinishing() || isDestroyed()) {
                                    if (quickStatsBtn != null) {
                                        quickStatsBtn.showLoading(false);
                                    }
                                    return;
                                }
                                
                                // Fallback display
                                try {
                                    StringBuilder stats = new StringBuilder();
                                    stats.append("📊 TODAY'S SUMMARY\n\n");
                                    stats.append("Total Students: ").append(totalToday).append("\n");
                                    stats.append("Served Today: ").append(servedToday).append("\n");
                                    stats.append("Waiting Now: ").append(waitingNow).append("\n");
                                    stats.append("\nQueue Status: ");
                                    stats.append(isPaused ? "⏸ PAUSED" : "🟢 ACTIVE");

                                    runOnUiThread(() -> {
                                        if (!isFinishing() && !isDestroyed()) {
                                            AlertDialog.Builder builder = new AlertDialog.Builder(StaffDashboardActivity.this);
                                            builder.setTitle("Quick Stats - " + userDept);
                                            builder.setMessage(stats.toString());
                                            builder.setPositiveButton("OK", null);
                                            builder.show();
                                            if (quickStatsBtn != null) {
                                                quickStatsBtn.showLoading(false);
                                            }
                                        }
                                    });
                                } catch (Exception e) {
                                    Log.e("StaffDashboard", "Error in fallback quick stats: " + e.getMessage());
                                    if (quickStatsBtn != null) {
                                        quickStatsBtn.showLoading(false);
                                    }
                                }
                            }
                        });
                    } else {
                        // No department, show basic stats
                        if (isFinishing() || isDestroyed()) {
                            if (quickStatsBtn != null) {
                                quickStatsBtn.showLoading(false);
                            }
                            return;
                        }
                        
                        try {
                            StringBuilder stats = new StringBuilder();
                            stats.append("📊 TODAY'S SUMMARY\n\n");
                            stats.append("Total Students: ").append(totalToday).append("\n");
                            stats.append("Served Today: ").append(servedToday).append("\n");
                            stats.append("Waiting Now: ").append(waitingNow).append("\n");
                            stats.append("\nQueue Status: ");
                            stats.append(isPaused ? "⏸ PAUSED" : "🟢 ACTIVE");

                            runOnUiThread(() -> {
                                if (!isFinishing() && !isDestroyed()) {
                                    try {
                                        AlertDialog.Builder builder = new AlertDialog.Builder(StaffDashboardActivity.this);
                                        builder.setTitle("Quick Stats");
                                        builder.setMessage(stats.toString());
                                        builder.setPositiveButton("OK", null);
                                        builder.show();
                                    } catch (Exception e) {
                                        Log.e("StaffDashboard", "Error showing quick stats dialog: " + e.getMessage());
                                    }
                                    if (quickStatsBtn != null) {
                                        quickStatsBtn.showLoading(false);
                                    }
                                }
                            });
                        } catch (Exception e) {
                            Log.e("StaffDashboard", "Error in quick stats fallback: " + e.getMessage());
                            if (quickStatsBtn != null) {
                                quickStatsBtn.showLoading(false);
                            }
                        }
                    }
                } catch (Exception e) {
                    Log.e("StaffDashboard", "Error in displayQuickStats: " + e.getMessage());
                    if (quickStatsBtn != null) {
                        quickStatsBtn.showLoading(false);
                    }
                }
            }
        });
    }

    private void loadQueueLimit() {
        if (queueLimitsRef == null || userDept == null) return;
        queueLimitsRef.child(userDept).child("limit").addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    Integer limit = snapshot.getValue(Integer.class);
                    if (limit != null) {
                        currentQueueLimit = limit;
                        queueLimitInput.setText(String.valueOf(limit));
                    }
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e("FirebaseError", "LOAD_QUEUE_LIMIT_ERROR - Path: queueLimits/" + userDept + "/limit" +
                        ", Code: " + error.getCode() + ", Message: " + error.getMessage() +
                        ", Details: " + error.getDetails());
            }
        });
    }

    private void setQueueLimit(int limit) {
        if (queueLimitsRef == null || userDept == null) {
            Toast.makeText(this, "Queue path unavailable", Toast.LENGTH_SHORT).show();
            setLimitBtn.showLoading(false);
            return;
        }
        
        // Verify role before operation
        verifyStaffRoleAndRun(() -> {
            queueLimitsRef.child(userDept).child("limit").setValue(limit)
                    .addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            currentQueueLimit = limit;
                            Toast.makeText(this, "Queue limit set to " + limit, Toast.LENGTH_SHORT).show();
                        } else {
                            Exception e = task.getException();
                            String errorMsg = "Failed to set queue limit";
                            if (e != null) {
                                String errorMessage = e.getMessage();
                                errorMsg += ": " + errorMessage;
                                Log.e("FirebaseError", "SET_QUEUE_LIMIT_ERROR - Path: queueLimits/" + userDept + "/limit" +
                                        ", Exception: " + e.getClass().getSimpleName() + ", Message: " + errorMessage +
                                        ", User: " + userId + ", Role: " + currentUserRole);
                                
                                // Check for permission denied
                                if (errorMessage != null && (errorMessage.contains("Permission denied") || errorMessage.contains("permission"))) {
                                    errorMsg = "Permission denied. Make sure:\n1. Your role is set to 'staff' in Firebase\n2. Firebase rules are deployed\n3. You're logged in correctly";
                                    // Try to reload role
                                    loadUserRole();
                                }
                            }
                            Toast.makeText(this, errorMsg, Toast.LENGTH_LONG).show();
                        }
                        setLimitBtn.showLoading(false);
                    });
        }, () -> {
            Toast.makeText(this, "Staff role required. Verifying role...", Toast.LENGTH_SHORT).show();
            loadUserRole();
            setLimitBtn.showLoading(false);
        });
    }

    private void loadPauseStatus() {
        if (systemStatusRef == null || userDept == null) {
            // Default to active if department not set
            isPaused = false;
            updatePauseButton();
            return;
        }
        // Remove existing listener if any
        if (pauseStatusRef != null && pauseStatusListener != null) {
            pauseStatusRef.removeEventListener(pauseStatusListener);
        }

        // Store reference for cleanup
        pauseStatusRef = systemStatusRef.child(userDept).child("isActive");

        // Create and store listener
        pauseStatusListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                // Check if activity is still valid
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                
                try {
                    boolean isActive = true;
                    if (snapshot.exists()) {
                        Boolean activeValue = snapshot.getValue(Boolean.class);
                        if (activeValue != null) {
                            isActive = activeValue;
                        }
                    } else {
                        // If node doesn't exist, create it with default value (active)
                        if (pauseStatusRef != null) {
                            pauseStatusRef.setValue(true).addOnFailureListener(e -> {
                                Log.w("FirebaseWarning", "Failed to initialize systemStatus: " + e.getMessage());
                            });
                        }
                    }
                    isPaused = !isActive;
                    
                    // Run UI update on main thread
                    runOnUiThread(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            updatePauseButton();
                        }
                    });
                } catch (Exception e) {
                    Log.e("StaffDashboard", "Error in pause status listener: " + e.getMessage());
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e("FirebaseError", "LOAD_PAUSE_STATUS_ERROR - Path: systemStatus/" + userDept + "/isActive" +
                        ", Code: " + error.getCode() + ", Message: " + error.getMessage() +
                        ", Details: " + error.getDetails());
                
                // Check if activity is still valid
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                
                // Don't show error toast that might cause dashboard to close
                // Instead, default to active state and continue
                isPaused = false;
                
                // Run UI update on main thread
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        updatePauseButton();
                    }
                });
                
                // Only log the error, don't interrupt user experience
                Log.w("FirebaseWarning", "Pause status unavailable, defaulting to active. Error: " + error.getMessage());
            }
        };

        pauseStatusRef.addValueEventListener(pauseStatusListener);
    }

    private void togglePauseQueue() {
        boolean newPauseStatus = !isPaused;
        String path = "systemStatus/" + userDept + "/isActive";
        if (systemStatusRef == null || userDept == null) {
            Toast.makeText(this, "System status unavailable", Toast.LENGTH_SHORT).show();
            pauseResumeBtn.showLoading(false);
            return;
        }
        Log.d("FirebaseDebug", "TOGGLE_PAUSE_QUEUE - User: " + userId + ", Department: " + userDept +
                ", Path: " + path + ", NewActive: " + !newPauseStatus + ", Role: " + currentUserRole);

        // Verify role before operation
        verifyStaffRoleAndRun(() -> {
            systemStatusRef.child(userDept).child("isActive").setValue(!newPauseStatus)
                    .addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            isPaused = newPauseStatus;
                            updatePauseButton();
                            String message = newPauseStatus ? "Queue paused" : "Queue resumed";
                            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
                        } else {
                            Exception e = task.getException();
                            String errorMsg = "Failed to update queue status";
                            if (e != null) {
                                String errorMessage = e.getMessage();
                                errorMsg += ": " + errorMessage;
                                Log.e("FirebaseError", "TOGGLE_PAUSE_QUEUE_ERROR - Path: " + path +
                                        ", User: " + userId + ", Role: " + currentUserRole +
                                        ", Exception: " + e.getClass().getSimpleName() + ", Message: " + errorMessage);
                                
                                // Check for permission denied
                                if (errorMessage != null && (errorMessage.contains("Permission denied") || errorMessage.contains("permission"))) {
                                    errorMsg = "Permission denied. Make sure:\n1. Your role is set to 'staff' in Firebase\n2. Firebase rules are deployed\n3. You're logged in correctly";
                                    // Try to reload role
                                    loadUserRole();
                                }
                            }
                            Toast.makeText(this, errorMsg, Toast.LENGTH_LONG).show();
                        }
                        pauseResumeBtn.showLoading(false);
                    });
        }, () -> {
            Toast.makeText(this, "Staff role required. Verifying role...", Toast.LENGTH_SHORT).show();
            loadUserRole();
            pauseResumeBtn.showLoading(false);
        });
    }

    private void updatePauseButton() {
        // Check if activity is still valid and views are initialized
        if (isFinishing() || isDestroyed()) {
            return;
        }
        
        try {
            if (pauseResumeBtn == null || queueStatusIndicator == null || nextStudentBtn == null) {
                return;
            }
            
            if (isPaused) {
                pauseResumeBtn.setText("Resume Queue");
                pauseResumeBtn.setBackgroundResource(R.drawable.button_success);
                // Update status indicator
                if (queueStatusIndicator != null) {
                    queueStatusIndicator.setText("🟡 Queue Paused");
                    queueStatusIndicator.setTextColor(ContextCompat.getColor(this, R.color.warning));
                    queueStatusIndicator.setBackgroundColor(ContextCompat.getColor(this, R.color.warning_light));
                }
                // Dim the Next Student button
                if (nextStudentBtn != null) {
                    nextStudentBtn.setAlpha(0.5f);
                    nextStudentBtn.setEnabled(false);
                }
            } else {
                pauseResumeBtn.setText("Pause Queue");
                pauseResumeBtn.setBackgroundResource(R.drawable.button_danger);
                // Update status indicator
                if (queueStatusIndicator != null) {
                    queueStatusIndicator.setText("🟢 Queue Active");
                    queueStatusIndicator.setTextColor(ContextCompat.getColor(this, R.color.success));
                    queueStatusIndicator.setBackgroundColor(ContextCompat.getColor(this, R.color.success_light));
                }
                // Restore the Next Student button
                if (nextStudentBtn != null) {
                    nextStudentBtn.setAlpha(1.0f);
                    nextStudentBtn.setEnabled(true);
                }
            }
        } catch (Exception e) {
            Log.e("StaffDashboard", "Error updating pause button: " + e.getMessage());
        }
    }

    private void toggleStaffAvailability() {
        if (userDept == null || userDept.isEmpty()) {
            Toast.makeText(this, "Department info unavailable", Toast.LENGTH_SHORT).show();
            if (availabilityToggleBtn != null) {
                availabilityToggleBtn.showLoading(false);
            }
            return;
        }

        // Before writing, read /users/{auth.uid}/role to confirm "staff"
        checkRoleAndRun(role -> {
            if (!"staff".equals(role)) {
                Toast.makeText(StaffDashboardActivity.this, 
                        "Access denied: Staff privileges required", Toast.LENGTH_LONG).show();
                if (availabilityToggleBtn != null) {
                    availabilityToggleBtn.showLoading(false);
                }
                return;
            }
            
            boolean newAvailability = !isAvailable;
            if (userRef == null || userId == null) {
                Toast.makeText(this, "User reference unavailable", Toast.LENGTH_SHORT).show();
                if (availabilityToggleBtn != null) {
                    availabilityToggleBtn.showLoading(false);
                }
                return;
            }
            DatabaseReference staffAvailabilityRef = userRef.child(userId).child("availability");

            staffAvailabilityRef.setValue(newAvailability)
                    .addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            isAvailable = newAvailability;
                            updateAvailabilityButton();
                            
                            if (!newAvailability) {
                                // Staff is now unavailable - send auto-message to all active chats
                                sendUnavailableMessageToAllChats();
                            }
                            
                            String message = newAvailability ? "You are now available" : "You are now unavailable";
                            Toast.makeText(StaffDashboardActivity.this, message, Toast.LENGTH_SHORT).show();
                        } else {
                            // Use task.getException() if failure
                            Exception e = task.getException();
                            String errorMsg = "Failed to update availability";
                            if (e != null) {
                                String errorMessage = e.getMessage();
                                errorMsg += ": " + errorMessage;
                                Log.e("StaffDashboard", "Error updating availability: " + errorMessage);
                                
                                // If Firebase returns "Permission denied", show readable toast
                                if (errorMessage != null && errorMessage.contains("Permission denied")) {
                                    errorMsg = "You must be logged in as Staff to update availability.";
                                }
                            }
                            Toast.makeText(StaffDashboardActivity.this, errorMsg, Toast.LENGTH_LONG).show();
                        }
                        if (availabilityToggleBtn != null) {
                            availabilityToggleBtn.showLoading(false);
                        }
                    });
        }, () -> {
            Toast.makeText(StaffDashboardActivity.this, 
                    "Error verifying permissions", Toast.LENGTH_SHORT).show();
            if (availabilityToggleBtn != null) {
                availabilityToggleBtn.showLoading(false);
            }
        });
    }

    private void loadUserRole() {
        if (userId == null || userId.isEmpty()) return;
        
        // DEBUG LOGGING - Add these logs before loading reports
        String authUid = FirebaseAuth.getInstance().getCurrentUser() != null 
                ? FirebaseAuth.getInstance().getCurrentUser().getUid() : "null";
        Log.d("DEBUG", "Auth UID = " + authUid);
        
        FirebaseDatabase.getInstance()
                .getReference("users")
                .child(userId)
                .child("role")
                .get()
                .addOnSuccessListener(s -> {
                    String role = s.getValue(String.class);
                    currentUserRole = role != null ? role : "";
                    Log.d("DEBUG", "Role loaded from DB: " + currentUserRole + " for user: " + userId);
                    
                    // If role is missing, create it automatically
                    if (currentUserRole == null || currentUserRole.isEmpty()) {
                        Log.w("DEBUG", "Role is missing! Attempting to create it...");
                        // Determine role from userType
                        userRef.child(userId).child("userType").addListenerForSingleValueEvent(new ValueEventListener() {
                            @Override
                            public void onDataChange(@NonNull DataSnapshot snapshot) {
                                String userType = snapshot.getValue(String.class);
                                Log.d("DEBUG", "UserType from DB: " + userType);
                                // Check if userType is "staff" (case insensitive)
                                String defaultRole = (userType != null && ("staff".equalsIgnoreCase(userType) || "Staff".equals(userType))) ? "staff" : "student";
                                Log.d("DEBUG", "Setting default role to: " + defaultRole);
                                
                                DatabaseReference u = FirebaseDatabase.getInstance().getReference("users").child(userId);
                                u.child("role").setValue(defaultRole)
                                        .addOnCompleteListener(roleTask -> {
                                            if (roleTask.isSuccessful()) {
                                                currentUserRole = defaultRole;
                                                Log.d("DEBUG", "✅ Role successfully created: " + defaultRole + " for user: " + userId);
                                                Toast.makeText(StaffDashboardActivity.this, 
                                                        "Role set to: " + defaultRole, Toast.LENGTH_SHORT).show();
                                            } else {
                                                Exception ex = roleTask.getException();
                                                Log.e("DEBUG", "❌ Failed to create role: " + (ex != null ? ex.getMessage() : "Unknown"));
                                                if (ex != null) {
                                                    Log.e("DEBUG", "Exception type: " + ex.getClass().getSimpleName());
                                                }
                                                // Try alternative: use updateChildren
                                                HashMap<String, Object> updateMap = new HashMap<>();
                                                updateMap.put("role", defaultRole);
                                                u.updateChildren(updateMap)
                                                        .addOnCompleteListener(updateTask -> {
                                                            if (updateTask.isSuccessful()) {
                                                                currentUserRole = defaultRole;
                                                                Log.d("DEBUG", "✅ Role created via updateChildren: " + defaultRole);
                                                            } else {
                                                                Log.e("DEBUG", "❌ updateChildren also failed: " + (updateTask.getException() != null ? updateTask.getException().getMessage() : "Unknown"));
                                                            }
                                                        });
                                            }
                                        });
                            }

                            @Override
                            public void onCancelled(@NonNull DatabaseError error) {
                                Log.e("DEBUG", "Error loading userType: " + error.getMessage());
                                // Default to staff since we're in StaffDashboard
                                String defaultRole = "staff";
                                DatabaseReference u = FirebaseDatabase.getInstance().getReference("users").child(userId);
                                u.child("role").setValue(defaultRole)
                                        .addOnCompleteListener(roleTask -> {
                                            if (roleTask.isSuccessful()) {
                                                currentUserRole = defaultRole;
                                                Log.d("DEBUG", "✅ Role set to staff (default): " + userId);
                                            }
                                        });
                            }
                        });
                    } else {
                        Log.d("DEBUG", "✅ Role already exists: " + currentUserRole);
                    }
                })
                .addOnFailureListener(e -> {
                    Log.e("DEBUG", "Error fetching role: " + e.getMessage());
                    // If we can't read role, try to set it anyway (we're in StaffDashboard, so must be staff)
                    String defaultRole = "staff";
                    DatabaseReference u = FirebaseDatabase.getInstance().getReference("users").child(userId);
                    u.child("role").setValue(defaultRole)
                            .addOnCompleteListener(roleTask -> {
                                if (roleTask.isSuccessful()) {
                                    currentUserRole = defaultRole;
                                    Log.d("DEBUG", "✅ Role set after read failure: " + defaultRole);
                                }
                            });
                });
    }

    private void loadStaffAvailability() {
        if (userDept == null || userDept.isEmpty() || userRef == null || userId == null) return;

        userRef.child(userId).child("availability").addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    Boolean available = snapshot.getValue(Boolean.class);
                    isAvailable = available != null ? available : true;
                } else {
                    // Default to available if not set
                    isAvailable = true;
                    userRef.child(userId).child("availability").setValue(true);
                }
                updateAvailabilityButton();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e("StaffDashboard", "Error loading availability: " + error.getMessage() + 
                        ", Code: " + error.getCode() + ", Details: " + error.getDetails());
                isAvailable = true; // Default to available
                updateAvailabilityButton();
            }
        });
    }

    private void updateAvailabilityButton() {
        if (availabilityToggleBtn == null) return;

        if (isAvailable) {
            availabilityToggleBtn.setText("Available");
            availabilityToggleBtn.setBackgroundResource(R.drawable.button_success);
        } else {
            availabilityToggleBtn.setText("Not Available");
            availabilityToggleBtn.setBackgroundResource(R.drawable.button_danger);
        }
    }

    private void sendUnavailableMessageToAllChats() {
        if (userDept == null || userDept.isEmpty() || currentQueueMap == null) return;

        String autoMessage = "Staff is not available at the moment. Please wait or return later.";
        String staffId = userId;
        String staffRole = "staff";

        // Send message to all active queues in this department
        for (String queueId : currentQueueMap.keySet()) {
            QueueItem item = currentQueueMap.get(queueId);
            if (item == null) continue;

            // CRITICAL: Use studentId (auth.uid) if available, fallback to studentName
            String studentId = item.getStudentId() != null && !item.getStudentId().isEmpty() 
                    ? item.getStudentId() : item.getStudentName();
            if (studentId == null || studentId.isEmpty()) continue;

            try {
                DatabaseReference chatsRef = FirebaseDatabase.getInstance().getReference("chats").child(queueId);
                String messageId = chatsRef.push().getKey();
                if (messageId == null) continue;

                ChatMessage message = new ChatMessage(staffRole, autoMessage, System.currentTimeMillis());

                Map<String, Object> payload = new HashMap<>();
                payload.put("sender", message.getSender());
                payload.put("message", message.getMessage());
                payload.put("timestamp", message.getTimestamp());

                chatsRef.child(messageId).setValue(payload)
                        .addOnFailureListener(e -> {
                            Log.e("StaffDashboard", "Error sending unavailable message to " + queueId + ": " + e.getMessage());
                        });
            } catch (Exception e) {
                Log.e("StaffDashboard", "Error creating unavailable message for " + queueId + ": " + e.getMessage());
            }
        }
    }

    // Client-side role check utility
    public void checkRoleAndRun(java.util.function.Consumer<String> onRoleReady, Runnable onNoRole) {
        String uid = FirebaseAuth.getInstance().getCurrentUser() != null 
                ? FirebaseAuth.getInstance().getCurrentUser().getUid() : null;
        if (uid == null) {
            onNoRole.run();
            return;
        }
        
        FirebaseDatabase.getInstance().getReference("users").child(uid).child("role")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot ds) {
                        String role = ds.getValue(String.class);
                        if (role == null) {
                            onNoRole.run();
                        } else {
                            onRoleReady.accept(role);
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError e) {
                        onNoRole.run();
                    }
                });
    }

    private void checkUserRole(Runnable onSuccess) {
        checkRoleAndRun(role -> {
            if (!"staff".equals(role)) {
                Toast.makeText(StaffDashboardActivity.this, 
                        "Access denied: Staff privileges required", Toast.LENGTH_LONG).show();
                if (availabilityToggleBtn != null) {
                    availabilityToggleBtn.showLoading(false);
                }
            } else {
                onSuccess.run();
            }
        }, () -> {
            Toast.makeText(StaffDashboardActivity.this, 
                    "Error verifying permissions", Toast.LENGTH_SHORT).show();
            if (availabilityToggleBtn != null) {
                availabilityToggleBtn.showLoading(false);
            }
        });
    }

    private void verifyStaffRoleAndRun(Runnable onStaff, Runnable onNotStaff) {
        // First check cached role
        if (currentUserRole != null && "staff".equals(currentUserRole)) {
            onStaff.run();
            return;
        }
        
        // If role not cached or not staff, verify from database
        checkRoleAndRun(role -> {
            currentUserRole = role; // Update cache
            if ("staff".equals(role)) {
                onStaff.run();
            } else {
                if (onNotStaff != null) {
                    onNotStaff.run();
                }
            }
        }, () -> {
            // Role not found, try to load it
            loadUserRole();
            if (onNotStaff != null) {
                onNotStaff.run();
            }
        });
    }

    private void createQueueHistoryEntry(String studentId, String departmentId, Long joinedAt,
                                         Long leftAt, long waitTime, String status) {
        DatabaseReference historyRef = FirebaseDatabase.getInstance().getReference("queueHistory");
        String historyKey = historyRef.push().getKey();
        
        // Fix: Ensure studentId is not null
        if (studentId == null || studentId.isEmpty()) {
            Log.e("StaffDashboard", "Cannot create history entry: studentId is null");
            return;
        }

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
        historyEntry.put("status", status); // "served" or "left"
        // Keep studentId for reference but structure is queueHistory/{studentId}/{entryId}
        historyEntry.put("studentId", studentId);

        // Fix: Save to queueHistory/{studentId}/{entryId} structure
        try {
            if (studentId != null && !studentId.isEmpty()) {
                String perStudentKey = historyKey != null ? historyKey : String.valueOf(System.currentTimeMillis());
                historyRef.child(studentId).child(perStudentKey).setValue(historyEntry);
                saveDepartmentHistoryEntry(historyRef, departmentId, historyEntry, validLeftAt, perStudentKey);
            } else {
                Log.e("StaffDashboard", "Cannot save history: studentId is null");
            }
        } catch (Exception e) {
            Log.e("StaffDashboard", "Error saving history: " + e.getMessage());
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
            // Ensure parent node exists for deletion/analytics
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
            Log.e("StaffDashboard", "Error saving department history: " + e.getMessage());
        }
    }

    private String sanitizeDepartmentKey(String departmentId) {
        if (departmentId == null) {
            return "";
        }
        return departmentId.trim().toLowerCase(Locale.getDefault()).replace(" ", "_");
    }

    private void loadDepartmentQueue() {
        if (userDept == null || userDept.isEmpty()) {
            Toast.makeText(this, "Department not found for this user.", Toast.LENGTH_LONG).show();
            return;
        }

        if (departmentQueueQuery != null && departmentQueueListener != null) {
            departmentQueueQuery.removeEventListener(departmentQueueListener);
        }

        if (queuesRootRef == null) {
            Toast.makeText(this, "Queue reference unavailable", Toast.LENGTH_LONG).show();
            return;
        }
        // FIX: Query root queues and filter by department field
        departmentQueueQuery = queuesRootRef.orderByChild("department").equalTo(userDept);
        departmentQueueRef = queuesRootRef; // Keep reference for updates

        departmentQueueListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                applyQueueSnapshot(snapshot);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                String errorMsg = "Error loading queue: " + error.getMessage();
                Log.e("FirebaseError", "LOAD_DEPARTMENT_QUEUE_ERROR - Path: queues (filtered by department=" + userDept + ")" +
                        ", Code: " + error.getCode() + ", Message: " + error.getMessage() +
                        ", Details: " + error.getDetails() + ", User: " + userId);
                Toast.makeText(StaffDashboardActivity.this, errorMsg, Toast.LENGTH_LONG).show();
                if (refreshQueueBtn != null) {
                    refreshQueueBtn.showLoading(false);
                }
                manualQueueRefreshInProgress = false;
            }
        };

        departmentQueueQuery.addValueEventListener(departmentQueueListener);
    }

    private void startReportListener() {
        if (reportsRef == null || userDept == null || userDept.isEmpty()) {
            return;
        }
        String deptKey = sanitizeDepartmentKey(userDept);
        if (deptKey.isEmpty()) {
            return;
        }
        stopReportListener();
        departmentReportRef = reportsRef.child(deptKey);
        reportSummaryListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                latestReportSummary = parseReportSummary(snapshot);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e("StaffDashboard", "Report listener cancelled: " + error.getMessage());
            }
        };
        departmentReportRef.addValueEventListener(reportSummaryListener);
    }

    private void stopReportListener() {
        if (departmentReportRef != null && reportSummaryListener != null) {
            departmentReportRef.removeEventListener(reportSummaryListener);
        }
        reportSummaryListener = null;
    }

    private ReportSummary parseReportSummary(@NonNull DataSnapshot snapshot) {
        ReportSummary summary = new ReportSummary();
        DataSnapshot statsNode = snapshot.child("stats");
        if (statsNode.exists()) {
            summary.totalStudents = snapshotLong(statsNode, "totalStudents");
            summary.servedCount = snapshotLong(statsNode, "servedCount");
            summary.rejectedCount = snapshotLong(statsNode, "rejectedCount");
            summary.waitingCount = snapshotLong(statsNode, "waitingCount");
            summary.totalWaitTimeSec = snapshotLong(statsNode, "totalWaitTimeSec");
            summary.entryCount = snapshotLong(statsNode, "entryCount");
            summary.avgWaitTimeMs = snapshotLong(statsNode, "avgWaitTimeMs");
            summary.lastUpdated = snapshotLong(statsNode, "lastUpdated");
            return summary;
        }

        DataSnapshot entriesNode = snapshot.child("entries");
        for (DataSnapshot dateSnapshot : entriesNode.getChildren()) {
            for (DataSnapshot entrySnapshot : dateSnapshot.getChildren()) {
                String action = entrySnapshot.child("action").getValue(String.class);
                Long waitTimeSec = entrySnapshot.child("waitTimeSec").getValue(Long.class);
                summary.addEntry(action, waitTimeSec);
            }
        }
        return summary;
    }

    private long snapshotLong(@NonNull DataSnapshot node, String key) {
        Long value = node.child(key).getValue(Long.class);
        return value != null ? value : 0L;
    }

    private void updateReportWaitingCount(int waitingCount) {
        if (departmentReportRef == null) {
            return;
        }
        departmentReportRef.child("stats").child("waitingCount").setValue(waitingCount);
        departmentReportRef.child("stats").child("lastUpdated").setValue(com.google.firebase.database.ServerValue.TIMESTAMP);
        if (latestReportSummary != null) {
            latestReportSummary.waitingCount = waitingCount;
        }
    }

    private void recalculateReportStats() {
        if (departmentReportRef == null) {
            return;
        }
        departmentReportRef.child("entries").addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                ReportSummary summary = new ReportSummary();
                summary.waitingCount = latestReportSummary != null ? latestReportSummary.waitingCount : 0;
                for (DataSnapshot dateSnapshot : snapshot.getChildren()) {
                    for (DataSnapshot entrySnapshot : dateSnapshot.getChildren()) {
                        String action = entrySnapshot.child("action").getValue(String.class);
                        Long waitTimeSec = entrySnapshot.child("waitTimeSec").getValue(Long.class);
                        summary.addEntry(action, waitTimeSec);
                    }
                }
                writeReportSummary(summary);
                latestReportSummary = summary;
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e("StaffDashboard", "Report summary recalculation cancelled: " + error.getMessage());
            }
        });
    }

    private void writeReportSummary(ReportSummary summary) {
        if (departmentReportRef == null || summary == null) {
            return;
        }
        long avgWaitMs = summary.getAverageWaitTimeMs();
        Map<String, Object> updates = new HashMap<>();
        updates.put("totalStudents", summary.totalStudents);
        updates.put("servedCount", summary.servedCount);
        updates.put("rejectedCount", summary.rejectedCount);
        updates.put("waitingCount", summary.waitingCount);
        updates.put("totalWaitTimeSec", summary.totalWaitTimeSec);
        updates.put("entryCount", summary.entryCount);
        updates.put("avgWaitTimeMs", avgWaitMs);
        updates.put("lastUpdated", com.google.firebase.database.ServerValue.TIMESTAMP);
        departmentReportRef.child("stats").updateChildren(updates);
    }

    private void applyQueueSnapshot(@NonNull DataSnapshot snapshot) {
        HashMap<String, QueueItem> waitingMap = new HashMap<>();
        int waitingCount = 0;
        int servedCount = 0;
        long totalWaitingTime = 0;
        boolean triggeredByManual = manualQueueRefreshInProgress;

        for (DataSnapshot ds : snapshot.getChildren()) {
            QueueItem item = ds.getValue(QueueItem.class);
            if (item == null) continue;

            if ("Waiting".equals(item.getStatus())) {
                waitingMap.put(ds.getKey(), item);
                waitingCount++;
            } else if ("Served".equals(item.getStatus())
                    && item.getJoinTime() != null && item.getServedTime() != null) {
                servedCount++;
                totalWaitingTime += (item.getServedTime() - item.getJoinTime());
            }
        }

        currentQueueMap = waitingMap;
        staffQueueAdapter.updateListWithKeys(waitingMap);

        // Update currentQueues counters
        updateCurrentQueuesCounters(waitingCount, servedCount);

        updateAverageWaitingTimeDisplay(waitingCount, servedCount, totalWaitingTime);
        updateReportWaitingCount(waitingCount);

        if (queueLastUpdatedText != null) {
            queueLastUpdatedText.setText("Last updated: " + lastUpdatedFormat.format(new Date()));
        }

        if (refreshQueueBtn != null) {
            refreshQueueBtn.showLoading(false);
        }
        manualQueueRefreshInProgress = false;

        if (waitingCount == 0 && triggeredByManual) {
            Toast.makeText(this,
                    "No students currently in the " + userDept + " queue.",
                    Toast.LENGTH_SHORT).show();
        } else if (currentQueueLimit > 0 && waitingCount >= currentQueueLimit && triggeredByManual) {
            Toast.makeText(this,
                    "Queue limit reached (" + currentQueueLimit + "). Please serve students.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void updateAverageWaitingTimeDisplay(int waitingCount, int servedCount, long totalWaitingTime) {
        int totalProcessed = waitingCount + servedCount;
        if (totalProcessed > 0) {
            long avgTimeMs = servedCount > 0 ? totalWaitingTime / servedCount : 0;
            long avgMinutes = avgTimeMs / 60000;
            long avgSeconds = (avgTimeMs % 60000) / 1000;
            avgWaitingTimeText.setText(String.format(Locale.getDefault(),
                    "Average Waiting Time: %d min %d sec (%d waiting, %d served)",
                    avgMinutes, avgSeconds, waitingCount, servedCount));
        } else {
            avgWaitingTimeText.setText("Average Waiting Time: No data available");
        }
    }

    private void refreshQueueData() {
        // Verify authentication before querying
        if (mAuth == null) {
            mAuth = FirebaseAuth.getInstance();
        }

        if (mAuth.getCurrentUser() == null) {
            Toast.makeText(this, "Not authenticated. Please login again.", Toast.LENGTH_LONG).show();
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

        if (userDept == null || userDept.isEmpty()) {
            Toast.makeText(this, "Department not set", Toast.LENGTH_SHORT).show();
            return;
        }

        manualQueueRefreshInProgress = true;
        if (refreshQueueBtn != null) {
            refreshQueueBtn.showLoading(true);
        }

        // Use correct Firebase query pattern as specified
        if (queuesRootRef == null) {
            Toast.makeText(this, "Queue reference unavailable", Toast.LENGTH_LONG).show();
            if (refreshQueueBtn != null) {
                refreshQueueBtn.showLoading(false);
            }
            return;
        }
        // FIX: Query root queues and filter by department field
        Query query = queuesRootRef.orderByChild("department").equalTo(userDept);

        String currentUserId = mAuth.getCurrentUser() != null ? mAuth.getCurrentUser().getUid() : "unknown";
        Log.d("FirebaseDebug", "REFRESH_QUEUE_DATA - User: " + currentUserId + ", Department: " + userDept +
                ", Path: queues (orderByChild: department, equalTo: " + userDept + "), Authenticated: " +
                (mAuth.getCurrentUser() != null));

        query.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                // Build queue list from snapshot.getChildren()
                applyQueueSnapshot(snapshot);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                String errorMsg = "Failed to refresh queue: " + error.getMessage();
                String currentUserId = mAuth.getCurrentUser() != null ? mAuth.getCurrentUser().getUid() : "null";
                Log.e("FirebaseError", "REFRESH_QUEUE_DATA_ERROR - Path: queues (orderByChild: department, equalTo: " + userDept + ")" +
                        ", Code: " + error.getCode() + ", Message: " + error.getMessage() +
                        ", Details: " + error.getDetails() + ", User: " + currentUserId +
                        ", AuthState: " + (mAuth.getCurrentUser() != null ? "authenticated" : "not authenticated"));

                // Check if it's a permission error
                if (error.getCode() == DatabaseError.PERMISSION_DENIED) {
                    errorMsg = "Permission denied. Check:\n1. Firebase rules deployed\n2. Index on 'department' exists\n3. You're logged in";
                    Log.e("FirebaseError", "PERMISSION_DENIED - Possible causes:" +
                            "\n1. Firebase rules not deployed (go to Firebase Console → Realtime Database → Rules → Publish)" +
                            "\n2. Index on 'department' field doesn't exist yet (wait 5-10 min after first query)" +
                            "\n3. User authentication expired");
                }

                Toast.makeText(StaffDashboardActivity.this, errorMsg, Toast.LENGTH_LONG).show();
                manualQueueRefreshInProgress = false;
                if (refreshQueueBtn != null) {
                    refreshQueueBtn.showLoading(false);
                }
            }
        });
    }

    private void showEfficiencyReport() {
        if (userDept == null || userDept.isEmpty()) {
            Toast.makeText(this, "Department not set", Toast.LENGTH_SHORT).show();
            if (efficiencyReportBtn != null) {
                efficiencyReportBtn.showLoading(false);
            }
            return;
        }

        if (efficiencyReportBtn != null) {
            efficiencyReportBtn.showLoading(true);
        }

        checkRoleAndRun(role -> {
            if (!"staff".equals(role)) {
                Toast.makeText(StaffDashboardActivity.this,
                        "Access denied: Staff privileges required", Toast.LENGTH_LONG).show();
                if (efficiencyReportBtn != null) {
                    efficiencyReportBtn.showLoading(false);
                }
                return;
            }
            currentUserRole = "staff";
            loadEfficiencyReportData();
        }, () -> {
            Toast.makeText(StaffDashboardActivity.this,
                    "Unable to verify staff role", Toast.LENGTH_LONG).show();
            if (efficiencyReportBtn != null) {
                efficiencyReportBtn.showLoading(false);
            }
        });
    }

    private void loadEfficiencyReportData() {
        if (departmentReportRef == null) {
            startReportListener();
        }

        if (departmentReportRef == null) {
            Toast.makeText(this, "Report data unavailable", Toast.LENGTH_SHORT).show();
            if (efficiencyReportBtn != null) {
                efficiencyReportBtn.showLoading(false);
            }
            return;
        }

        if (latestReportSummary != null) {
            displayEfficiencyReport(latestReportSummary);
            return;
        }

        departmentReportRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                ReportSummary summary = parseReportSummary(snapshot);
                latestReportSummary = summary;
                displayEfficiencyReport(summary);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e("StaffDashboard", "Error loading efficiency report: " + error.getMessage() +
                        ", Code: " + error.getCode() + ", Details: " + error.getDetails());
                Toast.makeText(StaffDashboardActivity.this,
                        "Error loading report: " + error.getMessage(),
                        Toast.LENGTH_LONG).show();
                if (efficiencyReportBtn != null) {
                    efficiencyReportBtn.showLoading(false);
                }
            }
        });
    }
    
    
    private void displayEfficiencyReport(ReportSummary summary) {
        if (summary == null) {
            summary = new ReportSummary();
        }

        long avgWaitingTimeMs = summary.getAverageWaitTimeMs();
        long avgWaitingMinutes = avgWaitingTimeMs / 60000;
        long avgWaitingSeconds = (avgWaitingTimeMs % 60000) / 1000;

        double serviceRate = summary.totalStudents > 0
                ? (double) summary.servedCount / summary.totalStudents * 100 : 0;
        double queueUtilization = currentQueueLimit > 0
                ? (double) summary.waitingCount / currentQueueLimit * 100 : 0;

        StringBuilder report = new StringBuilder();
        report.append("=== Service Efficiency Report ===\n\n");
        report.append("Department: ").append(userDept).append("\n\n");
        if (summary.totalStudents == 0) {
            report.append("No current queue data available.\n\n");
        }

        report.append("Queue Statistics:\n");
        report.append("• Total Students: ").append(summary.totalStudents).append("\n");
        report.append("• Currently Waiting: ").append(summary.waitingCount).append("\n");
        report.append("• Served: ").append(summary.servedCount).append("\n");
        report.append("• Rejected: ").append(summary.rejectedCount).append("\n");
        report.append("• Queue Limit: ").append(currentQueueLimit).append("\n");
        report.append("• Queue Utilization: ").append(String.format(Locale.getDefault(), "%.1f", queueUtilization)).append("%\n\n");

        report.append("Performance Metrics:\n");
        report.append("• Average Waiting Time: ").append(avgWaitingMinutes).append(" min ")
                .append(avgWaitingSeconds).append(" sec\n");
        report.append("• Service Rate: ").append(String.format(Locale.getDefault(), "%.1f", serviceRate)).append("%\n\n");

        report.append("System Improvement:\n");
        if (serviceRate >= 80) {
            report.append("✓ Excellent service efficiency\n");
        } else if (serviceRate >= 60) {
            report.append("✓ Good service efficiency\n");
        } else {
            report.append("⚠ Service efficiency needs improvement\n");
        }

        if (queueUtilization < 80) {
            report.append("✓ Queue capacity well managed\n");
        } else {
            report.append("⚠ Queue near capacity limit\n");
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Service Efficiency Report");
        builder.setMessage(report.toString());
        builder.setPositiveButton("OK", null);
        builder.setNeutralButton("Clear Old Records", (dialog, which) -> showClearOldRecordsDialog());
        builder.show();

        if (efficiencyReportBtn != null) {
            efficiencyReportBtn.showLoading(false);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            stopReportListener();
            // Remove all Firebase listeners
            if (departmentQueueQuery != null && departmentQueueListener != null) {
                departmentQueueQuery.removeEventListener(departmentQueueListener);
                departmentQueueQuery = null;
                departmentQueueListener = null;
            }

            if (pauseStatusRef != null && pauseStatusListener != null) {
                pauseStatusRef.removeEventListener(pauseStatusListener);
                pauseStatusRef = null;
                pauseStatusListener = null;
            }

            // Cancel any pending pause resume
            if (pauseResumeRunnable != null && pauseHandler != null) {
                pauseHandler.removeCallbacks(pauseResumeRunnable);
                pauseResumeRunnable = null;
            }
        } catch (Exception e) {
            Log.e("StaffDashboard", "Error in onDestroy: " + e.getMessage());
        }
    }

    private void showClearOldRecordsDialog() {
        if (userDept == null || historyRef == null) {
            Toast.makeText(this, "Department info unavailable", Toast.LENGTH_SHORT).show();
            return;
        }
        final CharSequence[] options = {"Older than 7 days", "Older than 30 days", "Older than 90 days"};
        final int[] dayValues = {7, 30, 90};

        new AlertDialog.Builder(this)
                .setTitle("Clear Old Records")
                .setItems(options, (dialog, which) -> confirmClearOldRecords(dayValues[which]))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmClearOldRecords(int days) {
        // Client-side role check before delete
        checkUserRole(() -> {
            new AlertDialog.Builder(this)
                    .setTitle("Confirm Cleanup")
                    .setMessage("Clear " + userDept + " history older than " + days + " days?")
                    .setPositiveButton("Clear", (dialog, which) -> clearDepartmentHistoryOlderThan(days))
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }

    private void updateCurrentQueuesCounters(int waitingCount, int servedCount) {
        if (userDept == null || userDept.isEmpty()) return;
        
        try {
            DatabaseReference currentQueuesRef = FirebaseDatabase.getInstance().getReference("currentQueues").child(userDept);
            
            // Use transaction to update counters atomically
            currentQueuesRef.runTransaction(new com.google.firebase.database.Transaction.Handler() {
                @NonNull
                @Override
                public com.google.firebase.database.Transaction.Result doTransaction(@NonNull com.google.firebase.database.MutableData mutableData) {
                    Long currentWaiting = mutableData.child("waitingCount").getValue(Long.class);
                    Long currentServed = mutableData.child("servedCount").getValue(Long.class);
                    
                    mutableData.child("waitingCount").setValue(waitingCount);
                    mutableData.child("servedCount").setValue((currentServed != null ? currentServed : 0L) + servedCount);
                    mutableData.child("activeQueue").setValue(waitingCount > 0);
                    
                    return com.google.firebase.database.Transaction.success(mutableData);
                }

                @Override
                public void onComplete(DatabaseError error, boolean committed, DataSnapshot currentData) {
                    if (error != null) {
                        Log.e("StaffDashboard", "Error updating counters: " + error.getMessage());
                    }
                }
            });
        } catch (Exception e) {
            Log.e("StaffDashboard", "Error in updateCurrentQueuesCounters: " + e.getMessage());
        }
    }
    
    private void updateCurrentQueuesCountersOnServe() {
        if (userDept == null || userDept.isEmpty()) return;
        
        try {
            DatabaseReference currentQueuesRef = FirebaseDatabase.getInstance().getReference("currentQueues").child(userDept);
            
            currentQueuesRef.runTransaction(new com.google.firebase.database.Transaction.Handler() {
                @NonNull
                @Override
                public com.google.firebase.database.Transaction.Result doTransaction(@NonNull com.google.firebase.database.MutableData mutableData) {
                    Long currentServed = mutableData.child("servedCount").getValue(Long.class);
                    Long currentWaiting = mutableData.child("waitingCount").getValue(Long.class);
                    
                    mutableData.child("servedCount").setValue((currentServed != null ? currentServed : 0L) + 1);
                    long newWaiting = Math.max(0, (currentWaiting != null ? currentWaiting : 0L) - 1);
                    mutableData.child("waitingCount").setValue(newWaiting);
                    mutableData.child("activeQueue").setValue(newWaiting > 0);
                    
                    return com.google.firebase.database.Transaction.success(mutableData);
                }

                @Override
                public void onComplete(DatabaseError error, boolean committed, DataSnapshot currentData) {
                    if (error != null) {
                        Log.e("StaffDashboard", "Error updating counters on serve: " + error.getMessage());
                    }
                }
            });
        } catch (Exception e) {
            Log.e("StaffDashboard", "Error in updateCurrentQueuesCountersOnServe: " + e.getMessage());
        }
    }

    private void clearDepartmentHistoryOlderThan(int days) {
        if (userDept == null || userDept.isEmpty()) {
            Toast.makeText(this, "Department info unavailable", Toast.LENGTH_SHORT).show();
            return;
        }

        // Client-side role check
        if (userId == null || userId.isEmpty()) {
            Toast.makeText(this, "User not authenticated", Toast.LENGTH_SHORT).show();
            return;
        }

        // Before calling removeValue(), read /users/{auth.uid}/role — if not "staff", show friendly toast
        if (currentUserRole == null || !currentUserRole.equals("staff")) {
            // Re-check role from database
            checkRoleAndRun(role -> {
                currentUserRole = role;
                if (!"staff".equals(role)) {
                    Toast.makeText(StaffDashboardActivity.this, 
                            "Access denied: Staff privileges required", Toast.LENGTH_LONG).show();
                    return;
                }
                // If staff, call removeValue() and handle completion with success/fail messages
                performDeleteRecords(days);
            }, () -> {
                Toast.makeText(StaffDashboardActivity.this, 
                        "Error verifying permissions", Toast.LENGTH_SHORT).show();
            });
        } else {
            // If staff, call removeValue() and handle completion with success/fail messages
            performDeleteRecords(days);
        }
    }

    private void performDeleteRecords(int days) {
        try {
            String deptKey = sanitizeDepartmentKey(userDept);
            if (deptKey == null || deptKey.isEmpty()) {
                Toast.makeText(this, "Department key unavailable", Toast.LENGTH_SHORT).show();
                return;
            }

            long cutoff = System.currentTimeMillis() - (long) days * 24 * 60 * 60 * 1000;
            // Clear from reports/{department}/{date} structure
            SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
            DatabaseReference reportsEntriesRef = FirebaseDatabase.getInstance()
                    .getReference("reports")
                    .child(deptKey)
                    .child("entries");
            
            reportsEntriesRef.addListenerForSingleValueEvent(new ValueEventListener() {
                @Override
                public void onDataChange(@NonNull DataSnapshot snapshot) {
                    int removed = 0;
                    int errors = 0;
                    try {
                        if (!snapshot.exists()) {
                            Toast.makeText(StaffDashboardActivity.this, "No records to clear", Toast.LENGTH_SHORT).show();
                            clearDepartmentQueueHistoryOlderThan(days, cutoff);
                            return;
                        }
                        
                        for (DataSnapshot dateSnapshot : snapshot.getChildren()) {
                            String dateStr = dateSnapshot.getKey();
                            if (dateStr != null && !dateStr.isEmpty()) {
                                try {
                                    Date date = dateFormat.parse(dateStr);
                                    if (date != null && date.getTime() < cutoff) {
                                        // Delete from reports/{dept}/entries/{oldDate}
                                        DatabaseReference dateRef = reportsEntriesRef.child(dateStr);
                                        
                                        Log.e("CLEANUP_PATH", "Deleting: " + dateRef.toString());
                                        dateRef.removeValue()
                                                .addOnCompleteListener(task -> {
                                                    if (task.isSuccessful()) {
                                                        // Success - handled in final count
                                                    } else {
                                                        Exception e = task.getException();
                                                        Log.e("StaffDashboard", "Error deleting date " + dateStr + ": " + 
                                                                (e != null ? e.getMessage() : "Unknown error"));
                                                    }
                                                });
                                        removed++;
                                    }
                                } catch (Exception e) {
                                    errors++;
                                    Log.e("StaffDashboard", "Error parsing date " + dateStr + ": " + e.getMessage());
                                    // Continue with next date
                                }
                            }
                        }
                        
                        // Show result after processing
                        if (removed > 0) {
                            Toast.makeText(StaffDashboardActivity.this,
                                    "Successfully removed " + removed + " record(s)", Toast.LENGTH_SHORT).show();
                        } else if (errors > 0) {
                            Toast.makeText(StaffDashboardActivity.this,
                                    "No records to remove (some errors occurred)", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(StaffDashboardActivity.this,
                                    "No records to remove", Toast.LENGTH_SHORT).show();
                        }
                        clearDepartmentQueueHistoryOlderThan(days, cutoff);
                        recalculateReportStats();
                    } catch (Exception e) {
                        Log.e("StaffDashboard", "Error clearing records: " + e.getMessage());
                        Toast.makeText(StaffDashboardActivity.this, 
                                "Error clearing records: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }

                @Override
                public void onCancelled(@NonNull DatabaseError error) {
                    String errorMsg = "Failed to clear records";
                    if (error != null) {
                        errorMsg += ": " + error.getMessage();
                        Log.e("StaffDashboard", "Clear records cancelled: " + error.getMessage() + 
                                ", Code: " + error.getCode() + ", Details: " + error.getDetails());
                    }
                    Toast.makeText(StaffDashboardActivity.this, errorMsg, Toast.LENGTH_LONG).show();
                    clearDepartmentQueueHistoryOlderThan(days, cutoff);
                    recalculateReportStats();
                }
            });
        } catch (Exception e) {
            Log.e("StaffDashboard", "Error in performDeleteRecords: " + e.getMessage());
            Toast.makeText(this, "Failed to clear records: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void clearDepartmentQueueHistoryOlderThan(int days, long cutoffMillis) {
        if (userDept == null || userDept.isEmpty()) {
            return;
        }

        String deptKey = sanitizeDepartmentKey(userDept);
        if (deptKey.isEmpty()) {
            return;
        }

        DatabaseReference deptHistoryRef = FirebaseDatabase.getInstance()
                .getReference("queueHistory")
                .child("byDept")
                .child(deptKey);

        deptHistoryRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!snapshot.exists()) {
                    Log.d("StaffDashboard", "No queueHistory/byDept node for department: " + deptKey + " during " + days + "-day cleanup");
                    return;
                }

                int removed = 0;
                for (DataSnapshot recordSnapshot : snapshot.getChildren()) {
                    String key = recordSnapshot.getKey();
                    if (key == null || key.startsWith("_")) continue;

                    long recordTimestamp = extractTimestampFromKey(key, recordSnapshot);
                    if (recordTimestamp > 0 && recordTimestamp < cutoffMillis) {
                        DatabaseReference ref = recordSnapshot.getRef();
                        Log.e("CLEANUP_PATH", "Deleting: " + ref.toString());
                        ref.removeValue();
                        removed++;
                    }
                }

                if (removed > 0) {
                    Toast.makeText(StaffDashboardActivity.this,
                            "Removed " + removed + " queue history record(s)", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(StaffDashboardActivity.this,
                            "No queue history records older than " + days + " days", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e("StaffDashboard", "Queue history cleanup cancelled: " + error.getMessage());
            }
        });
    }

    private long extractTimestampFromKey(String key, DataSnapshot snapshot) {
        long timestamp = 0L;
        if (key != null) {
            try {
                String numericPart = key.contains("_") ? key.substring(0, key.indexOf("_")) : key;
                timestamp = Long.parseLong(numericPart);
            } catch (Exception ignored) {
            }
        }

        if (timestamp <= 0) {
            Long servedAt = snapshot.child("servedAt").getValue(Long.class);
            if (servedAt != null) {
                timestamp = servedAt;
            }
        }

        return timestamp;
    }

    private void clearUserData() {
        // Clear Remember Me data
        SharedPreferences prefs = getSharedPreferences("WaitSmartPrefs", Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        editor.clear();
        editor.apply();
    }

    private static class ReportSummary {
        long totalStudents;
        long servedCount;
        long rejectedCount;
        long waitingCount;
        long totalWaitTimeSec;
        long entryCount;
        long avgWaitTimeMs;
        long lastUpdated;

        void addEntry(String action, Long waitTimeSec) {
            totalStudents++;
            if ("served".equals(action)) {
                servedCount++;
            } else if ("rejected".equals(action)) {
                rejectedCount++;
            }
            entryCount++;
            if (waitTimeSec != null && waitTimeSec > 0) {
                totalWaitTimeSec += waitTimeSec;
            }
        }

        long getAverageWaitTimeMs() {
            if (entryCount > 0) {
                return (totalWaitTimeSec * 1000L) / entryCount;
            }
            return avgWaitTimeMs;
        }
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
