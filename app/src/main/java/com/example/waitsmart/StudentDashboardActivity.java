package com.example.waitsmart;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.waitsmart.adapters.AchievementAdapter;
import com.example.waitsmart.adapters.AchievementAdapter;
import com.example.waitsmart.adapters.AchievementAdapter.AchievementItem;
import com.example.waitsmart.adapters.QueueHistoryAdapter;
import com.example.waitsmart.adapters.StudentQueueAdapter;
import com.example.waitsmart.models.QueueItem;
import com.example.waitsmart.ui.LoadingButton;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.Query;
import com.google.firebase.database.ValueEventListener;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class StudentDashboardActivity extends AppCompatActivity {

    private TextView welcomeText, queueLengthText, avgWaitingTimeText, smartSuggestionText, queueTrendsText, noHistoryText;
    private Spinner departmentSpinner;
    private LoadingButton submitBtn, logoutBtn, switchUserBtn;
    private RecyclerView queueRecycler, historyRecycler;
    private StudentQueueAdapter queueAdapter;
    private QueueHistoryAdapter historyAdapter;
    private RecyclerView achievementsRecycler;
    private AchievementAdapter achievementAdapter;
    private TextView achievementsEmptyText;
    private TextView queueStatusDepartmentText, queueStatusLabelText, queueStatusPositionText,
            queueStatusWaitText, queueStatusUpdatedText, queueStatusEmptyText;
    private View queueStatusContent;
    private androidx.cardview.widget.CardView queueLengthCard;

    private FirebaseAuth mAuth;
    private DatabaseReference queueRef, userRef, settingsRef, historyRef, achievementsRef;
    private String userId, userName;
    private String selectedDepartment = "";
    private TextView queuePausedText, activeQueueInfoText, historyLimitNote;

    // Location tracking
    private FusedLocationProviderClient fusedLocationClient;
    private LocationCallback locationCallback;
    private LocationRequest locationRequest;
    private Location initialLocation;
    private static final int LOCATION_PERMISSION_REQUEST_CODE = 1001;
    private static final double MAX_DISTANCE_METERS = 500.0; // 500 meters radius
    private Handler locationCheckHandler;
    private Runnable locationCheckRunnable;

    // Office hours (default: 8 AM - 5 PM)
    private static final int OFFICE_OPEN_HOUR = 8;
    private static final int OFFICE_CLOSE_HOUR = 17;

    // Queue monitoring
    private ValueEventListener queueListener;
    private String currentQueueKey = null;
    private String previousStatus = null; // Track previous status for change detection

    // Department queue status tracking
    private Map<String, Boolean> departmentQueueStatus = new HashMap<>(); // Maps department -> hasActiveQueue
    private ArrayAdapter<String> departmentAdapter; // Reference to spinner adapter
    private Query departmentQueueStatusQuery;
    private ActiveQueueInfo currentActiveQueueInfo;
    private LoadingButton clearHistoryBtn, refreshStatusBtn, chatBtn;
    private QueueStatusDisplay currentQueueStatusDisplay;
    private int lastKnownQueuePosition = -1;
    private boolean statusRefreshInProgress = false;

    private static final long HISTORY_RETENTION_MS = 30L * 24 * 60 * 60 * 1000; // 30 days
    private static final long FASTEST_THRESHOLD_MS = 5L * 60 * 1000;
    private static final long PATIENT_THRESHOLD_MS = 45L * 60 * 1000;

    private final Set<String> earnedAchievementIds = new HashSet<>();
    private ValueEventListener departmentQueueStatusListener; // Real-time listener for department queue status

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_student_dashboard);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("Student Dashboard");
        }

        welcomeText = findViewById(R.id.welcomeText);
        departmentSpinner = findViewById(R.id.departmentSpinner);
        submitBtn = findViewById(R.id.submitBtn);
        logoutBtn = findViewById(R.id.logoutBtn);
        switchUserBtn = findViewById(R.id.switchUserBtn);
        queueRecycler = findViewById(R.id.queueRecycler);
        queueLengthText = findViewById(R.id.queueLengthText);
        avgWaitingTimeText = findViewById(R.id.avgWaitingTimeText);
        smartSuggestionText = findViewById(R.id.smartSuggestionText);
        queueTrendsText = findViewById(R.id.queueTrendsText);
        queuePausedText = findViewById(R.id.queuePausedText);
        activeQueueInfoText = findViewById(R.id.activeQueueInfoText);
        historyLimitNote = findViewById(R.id.historyLimitNote);
        clearHistoryBtn = findViewById(R.id.clearHistoryBtn);
        refreshStatusBtn = findViewById(R.id.refreshStatusBtn);
        chatBtn = findViewById(R.id.chatBtn);
        queueStatusContent = findViewById(R.id.queueStatusContent);
        queueStatusDepartmentText = findViewById(R.id.queueStatusDepartment);
        queueStatusLabelText = findViewById(R.id.queueStatusLabel);
        queueStatusPositionText = findViewById(R.id.queueStatusPosition);
        queueStatusWaitText = findViewById(R.id.queueStatusWait);
        queueStatusUpdatedText = findViewById(R.id.queueStatusUpdated);
        queueStatusEmptyText = findViewById(R.id.queueStatusEmptyText);
        queueLengthCard = findViewById(R.id.queueLengthCard);
        historyRecycler = findViewById(R.id.historyRecycler);
        noHistoryText = findViewById(R.id.noHistoryText);

        mAuth = FirebaseAuth.getInstance();
        userId = mAuth.getCurrentUser().getUid();
        userRef = FirebaseDatabase.getInstance().getReference("users");
        queueRef = FirebaseDatabase.getInstance().getReference("queues");
        settingsRef = FirebaseDatabase.getInstance().getReference("queueSettings");
        historyRef = FirebaseDatabase.getInstance().getReference("queueHistory");
        achievementsRef = FirebaseDatabase.getInstance().getReference("student_achievements");

        // Setup RecyclerView for current queue
        queueRecycler.setLayoutManager(new LinearLayoutManager(this));
        queueAdapter = new StudentQueueAdapter(new ArrayList<>());
        queueRecycler.setAdapter(queueAdapter);

        // Setup RecyclerView for history
        historyRecycler.setLayoutManager(new LinearLayoutManager(this));
        historyAdapter = new QueueHistoryAdapter();
        historyRecycler.setAdapter(historyAdapter);

        achievementsRecycler = findViewById(R.id.achievementsRecycler);
        achievementsRecycler.setLayoutManager(new LinearLayoutManager(this));
        achievementAdapter = new AchievementAdapter();
        achievementsRecycler.setAdapter(achievementAdapter);
        achievementsEmptyText = findViewById(R.id.achievementsEmptyText);

        // Queue history will be loaded after userName is set

        if (historyLimitNote != null) {
            historyLimitNote.setText("Showing last 30 days");
            historyLimitNote.setVisibility(View.VISIBLE);
        }
        if (clearHistoryBtn != null) {
            clearHistoryBtn.setOnClickListener(v -> showClearHistoryDialog());
        }
        if (refreshStatusBtn != null) {
            refreshStatusBtn.setOnClickListener(v -> manualRefreshQueueStatus());
        }
        if (chatBtn != null) {
            chatBtn.setOnClickListener(v -> openChat());
            refreshChatButtonState();
        }
        updateQueueStatusCard(null);

        // Setup department spinner with favorites
        loadDepartmentsWithFavorites();

        // Department selection listener
        departmentSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                selectedDepartment = parent.getItemAtPosition(position).toString();
                updateQueueInfo(selectedDepartment);
                updateSmartSuggestion(selectedDepartment);
                checkPauseStatus(selectedDepartment);
                calculateQueueTrends(selectedDepartment);
                // Check if student is already in queue for this department
                updateJoinButtonState(selectedDepartment);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        // Initialize location services
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        setupLocationTracking();
        locationCheckHandler = new Handler(Looper.getMainLooper());

        // Request location permission
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.ACCESS_FINE_LOCATION},
                    LOCATION_PERMISSION_REQUEST_CODE);
        }

        // Get student name
        userRef.child(userId).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if(snapshot.exists()){
                    userName = snapshot.child("fullName").getValue(String.class);
                    welcomeText.setText("Welcome, " + userName);
                    // Initialize status tracking if student already has a queue entry
                    initializeStatusTracking();
                    // Load queue history after userName is set
                    loadQueueHistory();
                    // Check queue status for all departments
                    checkAllDepartmentsQueueStatus();
                    // Load achievements
                    loadAchievements();
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        });

        // Submit queue request
        submitBtn.setOnClickListener(v -> {
            submitBtn.showLoading(true);
            String department = departmentSpinner.getSelectedItem().toString();

            // Check if queue is paused
            settingsRef.child(department).child("isPaused").addListenerForSingleValueEvent(new ValueEventListener() {
                @Override
                public void onDataChange(@NonNull DataSnapshot snapshot) {
                    if (snapshot.exists()) {
                        Boolean paused = snapshot.getValue(Boolean.class);
                        if (paused != null && paused) {
                            Toast.makeText(StudentDashboardActivity.this,
                                    "Queue is paused. Please wait.", Toast.LENGTH_LONG).show();
                            submitBtn.showLoading(false);
                            return;
                        }
                    }

                    // Check office hours
                    if (!isOfficeHours()) {
                        showOfficeHoursDialog();
                        submitBtn.showLoading(false);
                        return;
                    }

                    // Check location before allowing student to join
                    checkLocationAndJoin(department);
                }

                @Override
                public void onCancelled(@NonNull DatabaseError error) {
                    // If check fails, proceed (default behavior)
                    if (!isOfficeHours()) {
                        showOfficeHoursDialog();
                        submitBtn.showLoading(false);
                        return;
                    }
                    checkLocationAndJoin(department);
                }
            });
        });

        // Switch User button (for demo/testing)
        switchUserBtn.setOnClickListener(v -> {
            switchUserBtn.showLoading(true);
            try {
                // Detach all Firebase listeners BEFORE signOut to prevent permission errors
                if (queueListener != null && queueRef != null) {
                    queueRef.removeEventListener(queueListener);
                    queueListener = null;
                }

                if (departmentQueueStatusQuery != null && departmentQueueStatusListener != null) {
                    departmentQueueStatusQuery.removeEventListener(departmentQueueStatusListener);
                    departmentQueueStatusQuery = null;
                    departmentQueueStatusListener = null;
                }

                // Stop location updates
                stopLocationUpdates();
                
                // Clear user data
                clearUserData();
                
                // Sign out and go to login
                mAuth.signOut();
                
                Intent intent = new Intent(StudentDashboardActivity.this, LoginActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                switchUserBtn.showLoading(false);
                finish();
            } catch (Exception e) {
                Log.e("StudentDashboard", "Error switching user: " + e.getMessage());
                switchUserBtn.showLoading(false);
                Toast.makeText(this, "Error switching user", Toast.LENGTH_SHORT).show();
            }
        });

        // Logout
        logoutBtn.setOnClickListener(v -> {
            logoutBtn.showLoading(true);
            try {
                // Detach all Firebase listeners BEFORE signOut
                if (queueListener != null && queueRef != null) {
                    queueRef.removeEventListener(queueListener);
                    queueListener = null;
                }

                if (departmentQueueStatusQuery != null && departmentQueueStatusListener != null) {
                    departmentQueueStatusQuery.removeEventListener(departmentQueueStatusListener);
                    departmentQueueStatusQuery = null;
                    departmentQueueStatusListener = null;
                }

                // Stop location tracking
                stopLocationUpdates();
                
                // Clear cached user data (Remember Me)
                clearUserData();
                
                // Sign out from Firebase
                mAuth.signOut();
                
                // Redirect to login
                Intent intent = new Intent(StudentDashboardActivity.this, LoginActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                logoutBtn.showLoading(false);
                finish();
            } catch (Exception e) {
                Log.e("StudentDashboard", "Error logging out: " + e.getMessage());
                logoutBtn.showLoading(false);
                Toast.makeText(this, "Error logging out", Toast.LENGTH_SHORT).show();
            }
        });

        loadQueueStatus();

        // Start monitoring queue info for selected department
        // Department will be set when spinner adapter is loaded
        departmentSpinner.post(() -> {
            if (departmentSpinner.getSelectedItem() != null) {
                selectedDepartment = departmentSpinner.getSelectedItem().toString();
                updateQueueInfo(selectedDepartment);
                updateSmartSuggestion(selectedDepartment);
                checkPauseStatus(selectedDepartment);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        startLocationUpdates();
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopLocationUpdates();
        // Remove queue listener to prevent memory leaks
        if (queueListener != null) {
            queueRef.removeEventListener(queueListener);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            // Clean up all Firebase listeners
            if (queueListener != null && queueRef != null) {
                queueRef.removeEventListener(queueListener);
                queueListener = null;
            }
            if (departmentQueueStatusListener != null && departmentQueueStatusQuery != null) {
                departmentQueueStatusQuery.removeEventListener(departmentQueueStatusListener);
                departmentQueueStatusQuery = null;
                departmentQueueStatusListener = null;
            }
            // Stop location updates
            stopLocationUpdates();
        } catch (Exception e) {
            Log.e("StudentDashboard", "Error in onDestroy: " + e.getMessage());
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startLocationUpdates();
            } else {
                Toast.makeText(this, "Location permission is required for queue monitoring", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void loadDepartmentsWithFavorites() {
        // Load user favorites
        userRef.child(userId).child("favorites").addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<String> favorites = new ArrayList<>();
                if (snapshot.exists()) {
                    for (DataSnapshot favSnapshot : snapshot.getChildren()) {
                        String fav = favSnapshot.getValue(String.class);
                        if (fav != null) {
                            favorites.add(fav);
                        }
                    }
                }

                // Build department list with favorites first
                String[] allDepartments = {"AEDT", "ICT", "Student Finance", "Library", "Admission Office"};
                List<String> departmentList = new ArrayList<>();

                // Add favorites first
                for (String fav : favorites) {
                    for (String dept : allDepartments) {
                        if (dept.equals(fav) && !departmentList.contains(dept)) {
                            departmentList.add(dept);
                        }
                    }
                }

                // Add remaining departments
                for (String dept : allDepartments) {
                    if (!departmentList.contains(dept)) {
                        departmentList.add(dept);
                    }
                }

                // Create adapter with icons and queue status
                departmentAdapter = new ArrayAdapter<String>(StudentDashboardActivity.this,
                        android.R.layout.simple_spinner_item, departmentList) {
                    @NonNull
                    @Override
                    public View getView(int position, View convertView, @NonNull ViewGroup parent) {
                        View view = super.getView(position, convertView, parent);
                        TextView textView = (TextView) view;
                        String dept = getItem(position);
                        if (dept != null) {
                            String icon = DepartmentUtils.getDepartmentIcon(dept);
                            Boolean hasActiveQueue = departmentQueueStatus.get(dept);
                            if (hasActiveQueue != null && hasActiveQueue) {
                                textView.setText(icon + " " + dept + " [ALREADY IN QUEUE]");
                                textView.setTextColor(getResources().getColor(android.R.color.holo_red_dark, null));
                            } else {
                                textView.setText(icon + " " + dept);
                                textView.setTextColor(getResources().getColor(android.R.color.black, null));
                            }
                        }
                        return view;
                    }

                    @Override
                    public View getDropDownView(int position, View convertView, @NonNull ViewGroup parent) {
                        View view = super.getDropDownView(position, convertView, parent);
                        TextView textView = (TextView) view;
                        String dept = getItem(position);
                        if (dept != null) {
                            String icon = DepartmentUtils.getDepartmentIcon(dept);
                            boolean isFavorite = favorites.contains(dept);
                            Boolean hasActiveQueue = departmentQueueStatus.get(dept);

                            String statusText = "";
                            if (hasActiveQueue != null && hasActiveQueue) {
                                statusText = " [ALREADY IN QUEUE]";
                                textView.setTextColor(getResources().getColor(android.R.color.holo_red_dark, null));
                            } else {
                                textView.setTextColor(getResources().getColor(android.R.color.black, null));
                            }

                            textView.setText(icon + " " + dept + (isFavorite ? " ⭐" : "") + statusText);
                        }
                        return view;
                    }
                };
                departmentAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                departmentSpinner.setAdapter(departmentAdapter);

                // Check queue status for all departments after adapter is set
                if (userName != null) {
                    checkAllDepartmentsQueueStatus();
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                // Fallback to default list
                String[] departments = {"AEDT", "ICT", "Student Finance", "Library", "Admission Office"};
                List<String> departmentList = new ArrayList<>(Arrays.asList(departments));

                departmentAdapter = new ArrayAdapter<String>(StudentDashboardActivity.this,
                        android.R.layout.simple_spinner_item, departmentList) {
                    @NonNull
                    @Override
                    public View getView(int position, View convertView, @NonNull ViewGroup parent) {
                        View view = super.getView(position, convertView, parent);
                        TextView textView = (TextView) view;
                        String dept = getItem(position);
                        if (dept != null) {
                            String icon = DepartmentUtils.getDepartmentIcon(dept);
                            Boolean hasActiveQueue = departmentQueueStatus.get(dept);
                            if (hasActiveQueue != null && hasActiveQueue) {
                                textView.setText(icon + " " + dept + " [ALREADY IN QUEUE]");
                                textView.setTextColor(getResources().getColor(android.R.color.holo_red_dark, null));
                            } else {
                                textView.setText(icon + " " + dept);
                                textView.setTextColor(getResources().getColor(android.R.color.black, null));
                            }
                        }
                        return view;
                    }

                    @Override
                    public View getDropDownView(int position, View convertView, @NonNull ViewGroup parent) {
                        View view = super.getDropDownView(position, convertView, parent);
                        TextView textView = (TextView) view;
                        String dept = getItem(position);
                        if (dept != null) {
                            String icon = DepartmentUtils.getDepartmentIcon(dept);
                            Boolean hasActiveQueue = departmentQueueStatus.get(dept);

                            String statusText = "";
                            if (hasActiveQueue != null && hasActiveQueue) {
                                statusText = " [ALREADY IN QUEUE]";
                                textView.setTextColor(getResources().getColor(android.R.color.holo_red_dark, null));
                            } else {
                                textView.setTextColor(getResources().getColor(android.R.color.black, null));
                            }

                            textView.setText(icon + " " + dept + statusText);
                        }
                        return view;
                    }
                };
                departmentAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                departmentSpinner.setAdapter(departmentAdapter);

                // Check queue status for all departments after adapter is set
                if (userName != null) {
                    checkAllDepartmentsQueueStatus();
                }
            }
        });
    }

    private void updateQueueLengthCardColor(int waitingCount) {
        if (queueLengthCard != null) {
            int color = DepartmentUtils.getQueueStatusColor(waitingCount);
            // Use a lighter version for card background
            int alpha = 0x20; // ~12% opacity
            int backgroundColor = (alpha << 24) | (color & 0x00FFFFFF);
            queueLengthCard.setCardBackgroundColor(backgroundColor);

            // Update text color for better contrast
            if (waitingCount <= 2) {
                queueLengthText.setTextColor(getResources().getColor(R.color.success, null));
            } else if (waitingCount <= 5) {
                queueLengthText.setTextColor(getResources().getColor(R.color.warning, null));
            } else {
                queueLengthText.setTextColor(getResources().getColor(R.color.error, null));
            }
        }
    }

    // Check pause status for department
    private void checkPauseStatus(String department) {
        if (department == null || department.isEmpty()) return;

        settingsRef.child(department).child("isPaused").addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    Boolean paused = snapshot.getValue(Boolean.class);
                    if (paused != null && paused) {
                        queuePausedText.setVisibility(View.VISIBLE);
                        submitBtn.setEnabled(false);
                        submitBtn.setAlpha(0.5f);
                    } else {
                        queuePausedText.setVisibility(View.GONE);
                        // Check queue status before enabling button
                        updateJoinButtonState(department);
                    }
                } else {
                    queuePausedText.setVisibility(View.GONE);
                    // Check queue status before enabling button
                    updateJoinButtonState(department);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e("PauseStatus", "Error checking pause status: " + error.getMessage());
            }
        });
    }

    // Feature 1 & 2: Real-Time Queue Length and Average Waiting Time Display
    private void updateQueueInfo(String department) {
        if (department == null || department.isEmpty()) return;

        // Query queues root and filter by department
        queueRef.orderByChild("department").equalTo(department)
                .addValueEventListener(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        int waitingCount = 0;
                        int servedCount = 0;
                        long totalWaitingTime = 0;
                        long currentTime = System.currentTimeMillis();
                        List<Long> waitingTimes = new ArrayList<>();

                        for (DataSnapshot ds : snapshot.getChildren()) {
                            QueueItem item = ds.getValue(QueueItem.class);
                            if (item != null) {
                                if ("Waiting".equals(item.getStatus())) {
                                    waitingCount++;
                                    if (item.getJoinTime() != null) {
                                        long waitTime = currentTime - item.getJoinTime();
                                        waitingTimes.add(waitTime);
                                        totalWaitingTime += waitTime;
                                    }
                                } else if ("Served".equals(item.getStatus()) && item.getJoinTime() != null && item.getServedTime() != null) {
                                    servedCount++;
                                    long waitTime = item.getServedTime() - item.getJoinTime();
                                    totalWaitingTime += waitTime;
                                }
                            }
                        }

                        // Update queue length display with icon
                        String deptIcon = DepartmentUtils.getDepartmentIcon(department);
                        queueLengthText.setText(deptIcon + " Queue Length: " + waitingCount + " people waiting");

                        // Update card background color based on waiting count
                        updateQueueLengthCardColor(waitingCount);

                        // Calculate and display average waiting time
                        int totalProcessed = waitingCount + servedCount;
                        if (totalProcessed > 0) {
                            long avgTimeMs = totalWaitingTime / totalProcessed;
                            long avgMinutes = avgTimeMs / 60000;
                            long avgSeconds = (avgTimeMs % 60000) / 1000;

                            String timeText = String.format("Estimated Waiting Time: %d min %d sec (based on %d served)",
                                    avgMinutes, avgSeconds, servedCount);
                            avgWaitingTimeText.setText(timeText);
                        } else {
                            avgWaitingTimeText.setText("Estimated Waiting Time: No data available yet");
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.e("QueueInfo", "Error loading queue info: " + error.getMessage());
                    }
                });
    }

    // Feature 3: Office Working Hours Restriction
    private boolean isOfficeHours() {
        Calendar calendar = Calendar.getInstance();
        int currentHour = calendar.get(Calendar.HOUR_OF_DAY);
        int currentDay = calendar.get(Calendar.DAY_OF_WEEK);

        // Check if it's a weekday (Monday-Friday)
        if (currentDay == Calendar.SATURDAY || currentDay == Calendar.SUNDAY) {
            return false;
        }

        // Check if within office hours
        return currentHour >= OFFICE_OPEN_HOUR && currentHour < OFFICE_CLOSE_HOUR;
    }

    private void showOfficeHoursDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Office Closed");
        builder.setMessage("Office hours are " + OFFICE_OPEN_HOUR + ":00 AM to " + OFFICE_CLOSE_HOUR + ":00 PM, Monday to Friday.\n\nPlease try again during office hours.");
        builder.setPositiveButton("OK", null);
        builder.show();
    }

    // Feature 4: Geotagging Detection
    private void setupLocationTracking() {
        locationRequest = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10000)
                .setMinUpdateIntervalMillis(5000)
                .build();

        locationCallback = new LocationCallback() {
            @Override
            public void onLocationResult(@NonNull LocationResult locationResult) {
                if (locationResult.getLastLocation() != null) {
                    Location currentLocation = locationResult.getLastLocation();

                    if (initialLocation == null) {
                        // Store initial location when student joins queue
                        initialLocation = currentLocation;
                    } else if (currentQueueKey != null) {
                        // Check if student has moved too far
                        float distance = initialLocation.distanceTo(currentLocation);
                        if (distance > MAX_DISTANCE_METERS) {
                            showLocationWarning(distance);
                        }
                    }
                }
            }
        };
    }

    private void startLocationUpdates() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            try {
                fusedLocationClient.requestLocationUpdates(locationRequest, locationCallback, Looper.getMainLooper());

                // Periodic check for location
                locationCheckRunnable = new Runnable() {
                    @Override
                    public void run() {
                        if (currentQueueKey != null && initialLocation != null) {
                            checkCurrentLocation();
                        }
                        locationCheckHandler.postDelayed(this, 30000); // Check every 30 seconds
                    }
                };
                locationCheckHandler.postDelayed(locationCheckRunnable, 30000);
            } catch (SecurityException e) {
                Log.e("Location", "Permission not granted", e);
            }
        }
    }

    private void stopLocationUpdates() {
        if (locationCallback != null) {
            fusedLocationClient.removeLocationUpdates(locationCallback);
        }
        if (locationCheckHandler != null && locationCheckRunnable != null) {
            locationCheckHandler.removeCallbacks(locationCheckRunnable);
        }
    }

    private void checkCurrentLocation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            fusedLocationClient.getLastLocation().addOnSuccessListener(location -> {
                if (location != null && initialLocation != null && currentQueueKey != null) {
                    float distance = initialLocation.distanceTo(location);
                    if (distance > MAX_DISTANCE_METERS) {
                        showLocationWarning(distance);
                    }
                }
            });
        }
    }

    private void showLocationWarning(float distance) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Location Warning");
        builder.setMessage(String.format("You have moved %.0f meters away from the office location.\n\nIf you continue to move away, you may be removed from the queue.", distance));
        builder.setPositiveButton("I'm Coming Back", null);
        builder.setNegativeButton("Remove Me", (dialog, which) -> {
            if (currentQueueKey != null) {
                queueRef.child(currentQueueKey).removeValue();
                currentQueueKey = null;
                initialLocation = null;
                Toast.makeText(this, "You have been removed from the queue", Toast.LENGTH_SHORT).show();
                loadQueueStatus();
            }
        });
        builder.show();
    }

    // Feature 5: Smart Appointment Suggestion with Peak Hours
    private void updateSmartSuggestion(String department) {
        if (department == null || department.isEmpty()) return;

        // First get peak hours
        calculatePeakHours(department);

        // Query queues root and filter by department
        queueRef.orderByChild("department").equalTo(department)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        int waitingCount = 0;
                        int servedToday = 0;
                        Calendar calendar = Calendar.getInstance();
                        int currentHour = calendar.get(Calendar.HOUR_OF_DAY);

                        for (DataSnapshot ds : snapshot.getChildren()) {
                            QueueItem item = ds.getValue(QueueItem.class);
                            if (item != null) {
                                if ("Waiting".equals(item.getStatus())) {
                                    waitingCount++;
                                } else if ("Served".equals(item.getStatus()) && item.getServedTime() != null) {
                                    Calendar servedCal = Calendar.getInstance();
                                    servedCal.setTimeInMillis(item.getServedTime());
                                    if (servedCal.get(Calendar.DAY_OF_YEAR) == calendar.get(Calendar.DAY_OF_YEAR)) {
                                        servedToday++;
                                    }
                                }
                            }
                        }

                        // Calculate best time suggestion
                        String suggestion = calculateBestTime(waitingCount, currentHour, servedToday);
                        smartSuggestionText.setText("Best Time to Join: " + suggestion);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        smartSuggestionText.setText("Best Time to Join: Unable to analyze");
                    }
                });
    }

    private void calculateQueueTrends(String department) {
        if (userName == null || userName.isEmpty()) {
            queueTrendsText.setText("📊 Queue Trends: No data available");
            return;
        }
        
        // Fix: Read from queueHistory/{studentId}/ directly
        DatabaseReference historyRef = FirebaseDatabase.getInstance().getReference("queueHistory").child(userName);
        
        historyRef.orderByChild("servedTime") // Sort by servedTime
                .limitToLast(200) // Analyze last 200 entries
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        Map<Integer, Integer> hourCounts = new HashMap<>();
                        int totalQueues = 0;
                        Set<String> departmentsVisited = new HashSet<>();
                        long totalWaitTime = 0;
                        int validWaitTimes = 0;

                        for (DataSnapshot ds : snapshot.getChildren()) {
                            try {
                                // Read from new structure: department, joinTime, servedTime, waitingDuration
                                String deptId = ds.child("department").getValue(String.class);
                                if (deptId == null) deptId = ds.child("departmentId").getValue(String.class); // Backward compat
                                
                                // Filter by department if specified
                                if (department != null && !department.isEmpty() && !department.equals(deptId)) {
                                    continue;
                                }
                                
                                Long joinTime = ds.child("joinTime").getValue(Long.class);
                                if (joinTime == null) joinTime = ds.child("joinedAt").getValue(Long.class); // Backward compat
                                
                                Long waitingDuration = ds.child("waitingDuration").getValue(Long.class);
                                if (waitingDuration == null) waitingDuration = ds.child("waitTime").getValue(Long.class); // Backward compat
                                
                                if (joinTime != null && joinTime > 0) {
                                    Calendar cal = Calendar.getInstance();
                                    cal.setTimeInMillis(joinTime);
                                    int hour = cal.get(Calendar.HOUR_OF_DAY);
                                    hourCounts.put(hour, hourCounts.getOrDefault(hour, 0) + 1);
                                    totalQueues++;
                                    
                                    if (deptId != null) {
                                        departmentsVisited.add(deptId);
                                    }
                                    
                                    if (waitingDuration != null && waitingDuration > 0) {
                                        totalWaitTime += waitingDuration;
                                        validWaitTimes++;
                                    }
                                }
                            } catch (Exception e) {
                                // Skip invalid entries
                                continue;
                            }
                        }

                        if (!hourCounts.isEmpty()) {
                            // Find busiest hours (hours with most entries)
                            int maxCount = 0;
                            int busiestStart = -1, busiestEnd = -1;

                            // Find quietest hours (hours with least entries, but > 0)
                            int minCount = Integer.MAX_VALUE;
                            int quietestStart = -1, quietestEnd = -1;

                            for (Map.Entry<Integer, Integer> entry : hourCounts.entrySet()) {
                                int count = entry.getValue();
                                int hour = entry.getKey();

                                // Track busiest
                                if (count > maxCount) {
                                    maxCount = count;
                                    busiestStart = hour;
                                    busiestEnd = hour;
                                } else if (count == maxCount && busiestStart != -1) {
                                    if (hour < busiestStart) busiestStart = hour;
                                    if (hour > busiestEnd) busiestEnd = hour;
                                }

                                // Track quietest (only hours with at least 1 entry)
                                if (count > 0 && count < minCount) {
                                    minCount = count;
                                    quietestStart = hour;
                                    quietestEnd = hour;
                                } else if (count == minCount && count > 0 && quietestStart != -1) {
                                    if (hour < quietestStart) quietestStart = hour;
                                    if (hour > quietestEnd) quietestEnd = hour;
                                }
                            }

                            // Format and display trends
                            String trendsText = "";
                            if (busiestStart != -1) {
                                String busiestTime = formatHourRange(busiestStart, busiestEnd);
                                trendsText = "Busiest: " + busiestTime;
                            }

                            if (quietestStart != -1 && minCount < maxCount) {
                                String quietestTime = formatHourRange(quietestStart, quietestEnd);
                                if (!trendsText.isEmpty()) trendsText += " | ";
                                trendsText += "Quietest: " + quietestTime;
                            }

                            // Add analytics summary
                            if (totalQueues > 0) {
                                if (!trendsText.isEmpty()) {
                                    trendsText += " | ";
                                }
                                trendsText += "Total: " + totalQueues + " queues";
                                if (departmentsVisited.size() > 0) {
                                    trendsText += ", " + departmentsVisited.size() + " dept(s)";
                                }
                                if (validWaitTimes > 0) {
                                    long avgWaitMinutes = (totalWaitTime / validWaitTimes) / 60000;
                                    trendsText += ", Avg wait: " + avgWaitMinutes + " min";
                                }
                            }
                            
                            if (!trendsText.isEmpty()) {
                                queueTrendsText.setText("📊 " + trendsText);
                            } else {
                                queueTrendsText.setText("📊 Queue Trends: Not enough data yet");
                            }
                        } else {
                            queueTrendsText.setText("📊 Queue Trends: No data available");
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        queueTrendsText.setText("📊 Queue Trends: Unable to analyze");
                        Log.e("QueueTrends", "Error calculating trends: " + error.getMessage());
                        // Set default fallback values
                        queueTrendsText.setText("📊 Queue Trends: No data available");
                    }
                });
    }

    private String formatHourRange(int startHour, int endHour) {
        // Format as "10AM-12PM" style
        int startDisplay = startHour % 12;
        if (startDisplay == 0) startDisplay = 12;
        String startAmPm = startHour < 12 ? "AM" : "PM";

        int endDisplay = (endHour + 1) % 12;
        if (endDisplay == 0) endDisplay = 12;
        String endAmPm = (endHour + 1) < 12 ? "AM" : "PM";

        return String.format("%d%s-%d%s", startDisplay, startAmPm, endDisplay, endAmPm);
    }

    private void calculatePeakHours(String department) {
        DatabaseReference historyRef = FirebaseDatabase.getInstance().getReference("queueHistory");
        historyRef.orderByChild("departmentId").equalTo(department)
                .limitToLast(100) // Analyze last 100 entries
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        Map<Integer, Integer> hourCounts = new HashMap<>();

                        for (DataSnapshot ds : snapshot.getChildren()) {
                            Long joinedAt = ds.child("joinedAt").getValue(Long.class);
                            if (joinedAt != null) {
                                Calendar cal = Calendar.getInstance();
                                cal.setTimeInMillis(joinedAt);
                                int hour = cal.get(Calendar.HOUR_OF_DAY);
                                hourCounts.put(hour, hourCounts.getOrDefault(hour, 0) + 1);
                            }
                        }

                        if (!hourCounts.isEmpty()) {
                            // Find peak hours (hours with most entries)
                            int maxCount = 0;
                            int peakStart = -1, peakEnd = -1;

                            for (Map.Entry<Integer, Integer> entry : hourCounts.entrySet()) {
                                if (entry.getValue() > maxCount) {
                                    maxCount = entry.getValue();
                                    peakStart = entry.getKey();
                                    peakEnd = entry.getKey();
                                } else if (entry.getValue() == maxCount && peakStart != -1) {
                                    if (entry.getKey() < peakStart) {
                                        peakStart = entry.getKey();
                                    }
                                    if (entry.getKey() > peakEnd) {
                                        peakEnd = entry.getKey();
                                    }
                                }
                            }

                            if (peakStart != -1) {
                                String peakHoursText = formatPeakHours(peakStart, peakEnd);
                                // Update smart suggestion to include peak hours
                                String currentText = smartSuggestionText.getText().toString();
                                if (!currentText.contains("Peak Hours:")) {
                                    smartSuggestionText.setText(currentText + "\nPeak Hours: " + peakHoursText);
                                }
                            }
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.e("PeakHours", "Error calculating peak hours: " + error.getMessage());
                    }
                });
    }

    private String formatPeakHours(int startHour, int endHour) {
        String startTime = formatHour(startHour);
        String endTime = formatHour(endHour + 1); // End hour is exclusive
        return startTime + " – " + endTime;
    }

    private String formatHour(int hour) {
        int displayHour = hour % 12;
        if (displayHour == 0) displayHour = 12;
        String amPm = hour < 12 ? "AM" : "PM";
        return String.format("%d:00 %s", displayHour, amPm);
    }

    private String calculateBestTime(int currentQueueLength, int currentHour, int servedToday) {
        // Smart suggestion logic
        if (currentQueueLength == 0) {
            return "Join now - Queue is empty!";
        } else if (currentQueueLength < 5) {
            return "Good time to join - Short queue (" + currentQueueLength + " people)";
        } else if (currentQueueLength < 10) {
            return "Moderate wait expected - " + currentQueueLength + " people ahead";
        } else {
            // Suggest better times
            if (currentHour < 10) {
                return "Queue is long. Try after 10 AM when it's usually quieter";
            } else if (currentHour >= 10 && currentHour < 14) {
                return "Peak hours. Consider joining after 2 PM";
            } else if (currentHour >= 14 && currentHour < 16) {
                return "Good time - Afternoon is usually less busy";
            } else {
                return "Queue is long. Try tomorrow morning (8-10 AM)";
            }
        }
    }

    // Combined check: Location + Queue Limit
    private void checkLocationAndJoin(String department) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Location permission required to join queue", Toast.LENGTH_LONG).show();
            submitBtn.showLoading(false);
            return;
        }

        fusedLocationClient.getLastLocation().addOnSuccessListener(location -> {
            if (location != null) {
                initialLocation = location;
                // Now check queue limit and join
                checkQueueLimitAndJoin(department);
            } else {
                Toast.makeText(this, "Unable to get location. Please enable GPS.", Toast.LENGTH_LONG).show();
                submitBtn.showLoading(false);
            }
        }).addOnFailureListener(e -> {
            Toast.makeText(this, "Failed to get location", Toast.LENGTH_LONG).show();
            submitBtn.showLoading(false);
        });
    }

    private void initializeStatusTracking() {
        // Check if student already has a queue entry and initialize previousStatus
        if (userName != null) {
            queueRef.orderByChild("studentName").equalTo(userName)
                    .addListenerForSingleValueEvent(new ValueEventListener() {
                        @Override
                        public void onDataChange(@NonNull DataSnapshot snapshot) {
                            for (DataSnapshot ds : snapshot.getChildren()) {
                                QueueItem item = ds.getValue(QueueItem.class);
                                if (item != null) {
                                    previousStatus = item.getStatus();
                                    break;
                                }
                            }
                        }

                        @Override
                        public void onCancelled(@NonNull DatabaseError error) {}
                    });
        }
    }

    private void loadQueueStatus(){
        // Remove previous listener if exists
        if (queueListener != null) {
            queueRef.removeEventListener(queueListener);
        }

        queueListener = queueRef.orderByChild("studentName").equalTo(userName)
                .addValueEventListener(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        ArrayList<QueueItem> queueList = new ArrayList<>();
                        HashMap<String, QueueItem> queueMap = new HashMap<>();
                        String currentStatus = null;
                        String foundQueueKey = null;
                        QueueStatusDisplay waitingDisplay = null;
                        QueueStatusDisplay completedDisplay = null;
                        long latestCompletedTime = -1L;
                        ActiveQueueInfo detectedActiveInfo = null;

                        // Check if student has any queue entries
                        boolean hasQueueEntry = false;
                        for(DataSnapshot ds: snapshot.getChildren()){
                            QueueItem item = ds.getValue(QueueItem.class);
                            if (item != null) {
                                hasQueueEntry = true;
                                foundQueueKey = ds.getKey();
                                currentStatus = item.getStatus();

                                if (detectedActiveInfo == null && "Waiting".equals(item.getStatus())) {
                                    detectedActiveInfo = new ActiveQueueInfo(ds.getKey(), item.getDepartment(), item.getStatus(), item.getJoinTime());
                                }

                                if ("Waiting".equals(item.getStatus())) {
                                    queueList.add(item);
                                    queueMap.put(ds.getKey(), item);
                                    currentQueueKey = ds.getKey(); // Track current queue entry
                                    if (waitingDisplay == null) {
                                        waitingDisplay = new QueueStatusDisplay(
                                                ds.getKey(),
                                                item.getDepartment(),
                                                item.getStatus(),
                                                item.getJoinTime(),
                                                item.getServedTime(),
                                                System.currentTimeMillis());
                                    }
                                } else if (isCompletedStatus(item.getStatus())) {
                                    long referenceTime = item.getServedTime() != null ? item.getServedTime() :
                                            (item.getJoinTime() != null ? item.getJoinTime() : 0);
                                    if (referenceTime >= latestCompletedTime) {
                                        latestCompletedTime = referenceTime;
                                        completedDisplay = new QueueStatusDisplay(
                                                ds.getKey(),
                                                item.getDepartment(),
                                                item.getStatus(),
                                                item.getJoinTime(),
                                                item.getServedTime(),
                                                referenceTime);
                                    }
                                }
                            }
                        }

                        // Real-time status feedback detection
                        if (hasQueueEntry && foundQueueKey != null) {
                            // Check if status changed from Waiting to Served
                            if (previousStatus != null && "Waiting".equals(previousStatus) && "Served".equals(currentStatus)) {
                                showServedFeedback();
                            }
                            previousStatus = currentStatus;
                        } else {
                            // Entry was removed (rejected)
                            if (previousStatus != null && "Waiting".equals(previousStatus)) {
                                showRejectedFeedback();
                            }
                            previousStatus = null;
                            currentQueueKey = null;
                            initialLocation = null;
                        }

                        queueAdapter.updateListWithKeys(queueMap);

                        // If no waiting queue, clear tracking
                        if (queueList.isEmpty() && currentStatus == null) {
                            currentQueueKey = null;
                            initialLocation = null;
                        }

                        handleActiveQueueState(detectedActiveInfo);
                        QueueStatusDisplay displayInfo = waitingDisplay != null ? waitingDisplay : completedDisplay;
                        updateQueueStatusCard(displayInfo);

                        // Update join button state based on current queue status
                        if (selectedDepartment != null && !selectedDepartment.isEmpty()) {
                            updateJoinButtonState(selectedDepartment);
                        }

                        if (statusRefreshInProgress) {
                            statusRefreshInProgress = false;
                            if (refreshStatusBtn != null) {
                                refreshStatusBtn.showLoading(false);
                            }
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        if (statusRefreshInProgress) {
                            statusRefreshInProgress = false;
                            if (refreshStatusBtn != null) {
                                refreshStatusBtn.showLoading(false);
                            }
                        }
                    }
                });
    }

    private void showServedFeedback() {
        showStatusToast("✅ Served in " + getStatusDepartmentLabel() + " - You can join again");
        // Show service rating dialog
        showServiceRatingDialog();
    }

    private void showServiceRatingDialog() {
        // Inflate custom dialog layout
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_service_feedback, null);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .setCancelable(false)
                .create();

        // Get UI elements
        ImageView star1 = dialogView.findViewById(R.id.star1);
        ImageView star2 = dialogView.findViewById(R.id.star2);
        ImageView star3 = dialogView.findViewById(R.id.star3);
        ImageView star4 = dialogView.findViewById(R.id.star4);
        ImageView star5 = dialogView.findViewById(R.id.star5);
        com.google.android.material.textfield.TextInputEditText commentInput = dialogView.findViewById(R.id.feedbackComment);
        Button btnSkip = dialogView.findViewById(R.id.btnSkip);
        Button btnSubmit = dialogView.findViewById(R.id.btnSubmit);

        ImageView[] stars = {star1, star2, star3, star4, star5};
        final int[] selectedRating = {0};

        // Star click listeners
        for (int i = 0; i < stars.length; i++) {
            final int rating = i + 1;
            stars[i].setOnClickListener(v -> {
                selectedRating[0] = rating;
                updateStarDisplay(stars, rating);
                btnSubmit.setEnabled(true);
            });
        }

        // Skip button
        btnSkip.setOnClickListener(v -> {
            dialog.dismiss();
        });

        // Submit button
        btnSubmit.setOnClickListener(v -> {
            String comment = commentInput.getText() != null ? commentInput.getText().toString().trim() : "";
            saveServiceFeedback(selectedRating[0], comment);
            dialog.dismiss();
            Toast.makeText(this, "Thank you for your feedback!", Toast.LENGTH_SHORT).show();
        });

        dialog.show();
    }

    private void updateStarDisplay(ImageView[] stars, int rating) {
        for (int i = 0; i < stars.length; i++) {
            if (i < rating) {
                stars[i].setImageResource(R.drawable.ic_star_filled);
            } else {
                stars[i].setImageResource(R.drawable.ic_star_empty);
            }
        }
    }

    private void saveServiceFeedback(int rating, String comment) {
        if (rating == 0) return; // No rating selected

        DatabaseReference feedbackRef = FirebaseDatabase.getInstance().getReference("serviceFeedback");
        String feedbackKey = feedbackRef.push().getKey();

        // Get current queue info to know which department
        if (currentQueueKey != null && selectedDepartment != null && !selectedDepartment.isEmpty()) {
            queueRef.child(currentQueueKey).addListenerForSingleValueEvent(new ValueEventListener() {
                @Override
                public void onDataChange(@NonNull DataSnapshot snapshot) {
                    QueueItem item = snapshot.getValue(QueueItem.class);
                    String department = item != null ? item.getDepartment() : selectedDepartment;

                    Map<String, Object> feedback = new HashMap<>();
                    feedback.put("studentId", userId);
                    feedback.put("studentName", userName);
                    feedback.put("department", department);
                    feedback.put("rating", rating);
                    feedback.put("comment", comment);
                    feedback.put("timestamp", System.currentTimeMillis());
                    feedback.put("date", new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
                            .format(new java.util.Date()));

                    if (feedbackKey != null) {
                        feedbackRef.child(feedbackKey).setValue(feedback);
                    }
                }

                @Override
                public void onCancelled(@NonNull DatabaseError error) {
                    // Still save feedback even if queue lookup fails
                    Map<String, Object> feedback = new HashMap<>();
                    feedback.put("studentId", userId);
                    feedback.put("studentName", userName);
                    feedback.put("department", selectedDepartment != null ? selectedDepartment : "Unknown");
                    feedback.put("rating", rating);
                    feedback.put("comment", comment);
                    feedback.put("timestamp", System.currentTimeMillis());
                    feedback.put("date", new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
                            .format(new java.util.Date()));

                    if (feedbackKey != null) {
                        feedbackRef.child(feedbackKey).setValue(feedback);
                    }
                }
            });
        } else {
            // Save feedback without department info if queue info not available
            Map<String, Object> feedback = new HashMap<>();
            feedback.put("studentId", userId);
            feedback.put("studentName", userName);
            feedback.put("department", selectedDepartment != null ? selectedDepartment : "Unknown");
            feedback.put("rating", rating);
            feedback.put("comment", comment);
            feedback.put("timestamp", System.currentTimeMillis());
            feedback.put("date", new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
                    .format(new java.util.Date()));

            if (feedbackKey != null) {
                feedbackRef.child(feedbackKey).setValue(feedback);
            }
        }
    }

    private void showRejectedFeedback() {
        showStatusToast("❌ You were rejected from the " + getStatusDepartmentLabel() + " queue - You can join again");
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Queue Status Update");
        builder.setMessage("❌ You were removed from the queue.");
        builder.setPositiveButton("OK", (dialog, which) -> {
            dialog.dismiss();
        });
        builder.setCancelable(false);
        builder.show();
    }

    private void checkQueueLimitAndJoin(String department) {
        // Ensure student is not already in any active queue across departments
        fetchActiveQueueEntry(activeInfo -> {
            if (activeInfo != null) {
                showAlreadyInQueueMessage(activeInfo);
                submitBtn.showLoading(false);
                handleActiveQueueState(activeInfo);
                return;
            }

            // Double-check that this department does not already have an active entry for the student
            checkExistingActiveQueue(department, hasActiveEntry -> {
                if (hasActiveEntry) {
                    showAlreadyInQueueMessage(department);
                    submitBtn.showLoading(false);
                    updateJoinButtonState(department);
                    return;
                }

                runQueueLimitCheck(department);
            });
        });
    }

    private void runQueueLimitCheck(String department) {
        settingsRef.child(department).child("queueLimit").addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                int queueLimitValue = 50; // Default limit
                if (snapshot.exists()) {
                    Integer limit = snapshot.getValue(Integer.class);
                    if (limit != null) {
                        queueLimitValue = limit;
                    }
                }
                final int queueLimit = queueLimitValue; // Make final for inner class

                // Query queues root and filter by department
                queueRef.orderByChild("department").equalTo(department)
                        .addListenerForSingleValueEvent(new ValueEventListener() {
                            @Override
                            public void onDataChange(@NonNull DataSnapshot snapshot) {
                                int waitingCount = 0;
                                for (DataSnapshot ds : snapshot.getChildren()) {
                                    QueueItem item = ds.getValue(QueueItem.class);
                                    if (item != null && "Waiting".equals(item.getStatus())) {
                                        waitingCount++;
                                    }
                                }

                                if (waitingCount >= queueLimit) {
                                    Toast.makeText(StudentDashboardActivity.this,
                                            "Queue limit reached (" + queueLimit + "). Please try again later.",
                                            Toast.LENGTH_LONG).show();
                                    submitBtn.showLoading(false);
                                } else {
                                    // Join the queue - Write to queues root (staff will filter by department)
                                    String queueId = queueRef.push().getKey();
                                    QueueItem queueItem = new QueueItem(userName, department, "Waiting");
                                    queueItem.setStudentId(userId); // CRITICAL: Set Firebase Auth UID
                                    currentQueueKey = queueId; // Track this queue entry

                                    queueRef.child(queueId).setValue(queueItem)
                                            .addOnCompleteListener(task -> {
                                                if(task.isSuccessful()){
                                                    previousStatus = "Waiting"; // Initialize status tracking
                                                    Toast.makeText(StudentDashboardActivity.this, "Request submitted! Location tracking active.", Toast.LENGTH_SHORT).show();
                                                    loadQueueStatus();
                                                    updateQueueInfo(department);
                                                    updateSmartSuggestion(department);
                                                    updateJoinButtonState(department);
                                                    handleFirstQueueAchievement(department);
                                                } else {
                                                    Toast.makeText(StudentDashboardActivity.this, "Failed to submit.", Toast.LENGTH_SHORT).show();
                                                }
                                                submitBtn.showLoading(false);
                                            });
                                }
                            }

                            @Override
                            public void onCancelled(@NonNull DatabaseError error) {
                                Toast.makeText(StudentDashboardActivity.this, "Error checking queue status", Toast.LENGTH_SHORT).show();
                                submitBtn.showLoading(false);
                            }
                        });
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                // If limit check fails, allow joining (default behavior) but still enforce active queue validation
                fetchActiveQueueEntry(activeInfo -> {
                    if (activeInfo != null) {
                        showAlreadyInQueueMessage(activeInfo);
                        submitBtn.showLoading(false);
                        handleActiveQueueState(activeInfo);
                        return;
                    }

                    // Write to queues root (staff will filter by department)
                    String queueId = queueRef.push().getKey();
                    QueueItem queueItem = new QueueItem(userName, department, "Waiting");
                    queueItem.setStudentId(userId); // CRITICAL: Set Firebase Auth UID
                    currentQueueKey = queueId;

                    queueRef.child(queueId).setValue(queueItem)
                            .addOnCompleteListener(task -> {
                                if(task.isSuccessful()){
                                    previousStatus = "Waiting"; // Initialize status tracking
                                    Toast.makeText(StudentDashboardActivity.this, "Request submitted!", Toast.LENGTH_SHORT).show();
                                    loadQueueStatus();
                                    updateQueueInfo(department);
                                    updateSmartSuggestion(department);
                                    updateJoinButtonState(department);
                                    handleFirstQueueAchievement(department);
                                } else {
                                    Toast.makeText(StudentDashboardActivity.this, "Failed to submit.", Toast.LENGTH_SHORT).show();
                                }
                                submitBtn.showLoading(false);
                            });
                });
            }
        });
    }

    /**
     * Check if student already has an active queue entry (status "Waiting")
     * in the specified department
     * @param department The department to check
     * @param callback Callback with true if active entry exists, false otherwise
     */
    private void checkExistingActiveQueue(String department, OnCheckComplete callback) {
        if (userName == null || department == null || department.isEmpty()) {
            callback.onComplete(false);
            return;
        }

        // Query queues root and filter by department and studentName
        queueRef.orderByChild("department").equalTo(department)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        boolean hasActiveEntry = false;
                        for (DataSnapshot ds : snapshot.getChildren()) {
                            QueueItem item = ds.getValue(QueueItem.class);
                            if (item != null
                                    && userName.equals(item.getStudentName())
                                    && department.equals(item.getDepartment())
                                    && "Waiting".equals(item.getStatus())) {
                                hasActiveEntry = true;
                                break;
                            }
                        }
                        callback.onComplete(hasActiveEntry);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        // On error, assume no active entry (allow join)
                        Log.e("QueueCheck", "Error checking existing queue: " + error.getMessage());
                        callback.onComplete(false);
                    }
                });
    }

    /**
     * Interface for async queue check callback
     */
    private interface OnCheckComplete {
        void onComplete(boolean hasActiveEntry);
    }

    /**
     * Update join button state based on whether student is already in queue for selected department
     */
    private void updateJoinButtonState(String department) {
        if (department == null || department.isEmpty() || userName == null) {
            return;
        }

        if (currentActiveQueueInfo != null) {
            submitBtn.setEnabled(false);
            submitBtn.setAlpha(0.5f);
            return;
        }

        checkExistingActiveQueue(department, hasActiveEntry -> {
            // Update department queue status map
            departmentQueueStatus.put(department, hasActiveEntry);

            // Refresh adapter to show updated status
            if (departmentAdapter != null) {
                runOnUiThread(() -> departmentAdapter.notifyDataSetChanged());
            }

            if (hasActiveEntry) {
                // Disable button and show visual feedback
                submitBtn.setEnabled(false);
                submitBtn.setAlpha(0.5f);
            } else {
                // Enable button
                submitBtn.setEnabled(true);
                submitBtn.setAlpha(1.0f);
            }
        });
    }

    private void fetchActiveQueueEntry(OnActiveQueueResult callback) {
        if (userName == null) {
            callback.onResult(null);
            return;
        }

        queueRef.orderByChild("studentName").equalTo(userName)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        for (DataSnapshot ds : snapshot.getChildren()) {
                            QueueItem item = ds.getValue(QueueItem.class);
                            if (item != null && "Waiting".equals(item.getStatus())) {
                                callback.onResult(new ActiveQueueInfo(ds.getKey(), item.getDepartment(), item.getStatus(), item.getJoinTime()));
                                return;
                            }
                        }
                        callback.onResult(null);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.e("ActiveQueueCheck", "Error checking active queue: " + error.getMessage());
                        callback.onResult(null);
                    }
                });
    }

    private void handleActiveQueueState(ActiveQueueInfo info) {
        currentActiveQueueInfo = info;
        updateActiveQueueInfoUI(info);
        if (info == null) {
            lastKnownQueuePosition = -1;
        }

        if (info != null) {
            submitBtn.setEnabled(false);
            submitBtn.setAlpha(0.5f);
        } else if (selectedDepartment != null && !selectedDepartment.isEmpty()
                && (queuePausedText == null || queuePausedText.getVisibility() != View.VISIBLE)) {
            updateJoinButtonState(selectedDepartment);
        }
    }

    private void updateActiveQueueInfoUI(ActiveQueueInfo info) {
        if (activeQueueInfoText == null) return;

        runOnUiThread(() -> {
            if (info == null) {
                activeQueueInfoText.setVisibility(View.GONE);
                activeQueueInfoText.setText("");
            } else {
                activeQueueInfoText.setText("Currently in the " + info.department + " queue – calculating position...\nYou must leave your current queue before joining another.");
                fetchAndDisplayQueuePosition(info);
                activeQueueInfoText.setVisibility(View.VISIBLE);
            }
        });
    }

    private void fetchAndDisplayQueuePosition(ActiveQueueInfo info) {
        if (info == null || info.department == null) return;

        calculateQueuePosition(info.department, info.queueKey, position -> runOnUiThread(() -> {
            if (currentActiveQueueInfo != null && info.queueKey != null
                    && info.queueKey.equals(currentActiveQueueInfo.queueKey)) {
                if (position > 0) {
                    activeQueueInfoText.setText("Currently in the " + info.department + " queue – Position #" + position + "\nYou must leave your current queue before joining another.");
                } else {
                    activeQueueInfoText.setText("Currently in the " + info.department + " queue.\nYou must leave your current queue before joining another.");
                }
            }
        }));
    }

    private void showAlreadyInQueueMessage(String department) {
        Toast.makeText(StudentDashboardActivity.this,
                "You are already in the " + department + " queue. Leave it first.",
                Toast.LENGTH_LONG).show();
    }

    private void showAlreadyInQueueMessage(ActiveQueueInfo info) {
        String department = (info != null && info.department != null) ? info.department : "current";
        showAlreadyInQueueMessage(department);
    }

    private interface OnActiveQueueResult {
        void onResult(ActiveQueueInfo info);
    }

    private static class ActiveQueueInfo {
        final String queueKey;
        final String department;
        final String status;
        final Long joinTime;

        ActiveQueueInfo(String queueKey, String department, String status, Long joinTime) {
            this.queueKey = queueKey;
            this.department = department;
            this.status = status;
            this.joinTime = joinTime;
        }
    }

    /**
     * Check queue status for all departments and update the spinner
     */
    private void checkAllDepartmentsQueueStatus() {
        if (userName == null) {
            return;
        }

        String[] allDepartments = {"AEDT", "ICT", "Student Finance", "Library", "Admission Office"};

        // Initialize all departments to false
        for (String dept : allDepartments) {
            departmentQueueStatus.put(dept, false);
        }

        // Query all queue entries for this student
        queueRef.orderByChild("studentName").equalTo(userName)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        for (DataSnapshot ds : snapshot.getChildren()) {
                            QueueItem item = ds.getValue(QueueItem.class);
                            if (item != null) {
                                String dept = item.getDepartment();
                                String status = item.getStatus();

                                // Mark as active if status is "Waiting" or "In Progress"
                                if (dept != null && "Waiting".equals(status)) {
                                    departmentQueueStatus.put(dept, true);
                                }
                            }
                        }

                        // Update spinner adapter to reflect queue status
                        if (departmentAdapter != null) {
                            runOnUiThread(() -> departmentAdapter.notifyDataSetChanged());
                        }
                    }

                     @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.e("QueueStatus", "Error checking all departments queue status: " + error.getMessage());
                    }
                });

        // Set up real-time listener to update status when queue changes
        setupDepartmentQueueStatusListener();
    }

    /**
     * Set up real-time listener to update department queue status when queue changes
     */
    private void setupDepartmentQueueStatusListener() {
        if (userName == null) {
            return;
        }

        // Remove previous listener if exists
        if (departmentQueueStatusListener != null && departmentQueueStatusQuery != null) {
            departmentQueueStatusQuery.removeEventListener(departmentQueueStatusListener);
        }

        // Listen to all queue entries for this student
        departmentQueueStatusListener = new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        // Reset all departments to false first
                        String[] allDepartments = {"AEDT", "ICT", "Student Finance", "Library", "Admission Office"};
                        for (String dept : allDepartments) {
                            departmentQueueStatus.put(dept, false);
                        }

                        // Update based on current queue entries
                        for (DataSnapshot ds : snapshot.getChildren()) {
                            QueueItem item = ds.getValue(QueueItem.class);
                            if (item != null) {
                                String dept = item.getDepartment();
                                String status = item.getStatus();

                                // Mark as active if status is "Waiting" or "In Progress"
                                if (dept != null && "Waiting".equals(status)) {
                                    departmentQueueStatus.put(dept, true);
                                }
                            }
                        }

                        // Update spinner adapter to reflect queue status
                        if (departmentAdapter != null) {
                            runOnUiThread(() -> departmentAdapter.notifyDataSetChanged());
                        }

                        // Update join button state for currently selected department
                        if (selectedDepartment != null && !selectedDepartment.isEmpty()) {
                            Boolean hasActiveQueue = departmentQueueStatus.get(selectedDepartment);
                            if (hasActiveQueue != null && hasActiveQueue) {
                                submitBtn.setEnabled(false);
                                submitBtn.setAlpha(0.5f);
                            } else {
                                // Only enable if not paused
                                // checkPauseStatus will handle the pause check
                                updateJoinButtonState(selectedDepartment);
                            }
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.e("QueueStatus", "Error in real-time queue status listener: " + error.getMessage());
                    }
                };

        departmentQueueStatusQuery = queueRef.orderByChild("studentName").equalTo(userName);
        departmentQueueStatusQuery.addValueEventListener(departmentQueueStatusListener);
    }

    private void loadQueueHistory() {
        if (historyRef == null || userId == null) return;

        // FIX: Use Firebase Auth UID instead of userName
        // This ensures it matches the authenticated user and Firebase rules
        DatabaseReference studentHistoryRef = historyRef.child(userId);
        
        studentHistoryRef.orderByChild("servedTime") // Sort by servedTime (timestamp)
                .limitToLast(20) // Show last 20 entries
                .addValueEventListener(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        List<QueueHistoryAdapter.QueueHistoryItem> historyList = new ArrayList<>();
                        long currentTime = System.currentTimeMillis();
                        long retentionCutoff = currentTime - HISTORY_RETENTION_MS;
                        List<String> staleKeys = new ArrayList<>();

                        for (DataSnapshot ds : snapshot.getChildren()) {
                            // Read from new structure: department, joinTime, servedTime, waitingDuration
                            String department = ds.child("department").getValue(String.class);
                            Long joinTime = ds.child("joinTime").getValue(Long.class);
                            Long servedTime = ds.child("servedTime").getValue(Long.class);
                            Long waitingDuration = ds.child("waitingDuration").getValue(Long.class);
                            String status = ds.child("status").getValue(String.class);
                            
                            // Map old field names for backward compatibility
                            if (department == null) department = ds.child("departmentId").getValue(String.class);
                            if (joinTime == null) joinTime = ds.child("joinedAt").getValue(Long.class);
                            if (servedTime == null) servedTime = ds.child("leftAt").getValue(Long.class);
                            if (waitingDuration == null) waitingDuration = ds.child("waitTime").getValue(Long.class);

                            if (department == null || status == null) continue;

                            // Validate timestamps
                            long minValidTimestamp = 946684800000L; // Jan 1, 2000
                            long maxValidTimestamp = currentTime + (24 * 60 * 60 * 1000);

                            // Use servedTime as reference time for retention
                            Long referenceTime = servedTime != null ? servedTime : joinTime;
                            if (referenceTime != null && referenceTime < retentionCutoff) {
                                if (ds.getKey() != null) {
                                    staleKeys.add(ds.getKey());
                                }
                                continue;
                            }

                            // Validate joinTime
                            if (joinTime == null || joinTime <= 0 || joinTime < minValidTimestamp || joinTime > maxValidTimestamp) {
                                continue;
                            }

                            // Validate servedTime
                            long validServedTime = servedTime != null ? servedTime : currentTime;
                            if (servedTime == null || servedTime <= 0 || servedTime < minValidTimestamp) {
                                validServedTime = currentTime;
                            } else if (servedTime > maxValidTimestamp) {
                                validServedTime = currentTime;
                            }

                            // Ensure servedTime is not before joinTime
                            if (validServedTime < joinTime) {
                                validServedTime = joinTime + (5 * 60 * 1000);
                            }

                            // Use servedTime as display date
                            long displayDate = validServedTime;

                            // Use waitingDuration if available, otherwise calculate
                            long calculatedWaitTime = waitingDuration != null ? waitingDuration : (validServedTime - joinTime);

                            // Validate wait time is reasonable (0 to 120 minutes max)
                            long maxWaitTime = 120 * 60 * 1000; // 120 minutes in milliseconds
                            if (calculatedWaitTime < 0) {
                                calculatedWaitTime = 0;
                            } else if (calculatedWaitTime > maxWaitTime) {
                                // If wait time exceeds max, it might be bad data - use a reasonable default
                                // But don't cap it, instead skip entries with clearly invalid data
                                // Only cap if it's slightly over (maybe 2 hours max)
                                long absoluteMax = 180 * 60 * 1000; // 3 hours absolute max
                                if (calculatedWaitTime > absoluteMax) {
                                    // Skip entries with clearly invalid wait times
                                    continue;
                                } else {
                                    calculatedWaitTime = maxWaitTime;
                                }
                            }

                            // Final validation - ensure display date is reasonable
                            if (displayDate > currentTime + (60 * 60 * 1000)) {
                                // If more than 1 hour in future, use current time
                                displayDate = currentTime;
                            }

                            // Only add if we have valid data
                            if (displayDate >= minValidTimestamp && displayDate <= maxValidTimestamp && calculatedWaitTime >= 0) {
                                historyList.add(new QueueHistoryAdapter.QueueHistoryItem(
                                        department,
                                        displayDate, // Use validated date
                                        calculatedWaitTime, // Use recalculated wait time
                                        status
                                ));
                            }
                        }

                        if (!staleKeys.isEmpty()) {
                            for (String key : staleKeys) {
                                try {
                                    studentHistoryRef.child(key).removeValue();
                                } catch (Exception e) {
                                    Log.e("QueueHistory", "Error removing stale key: " + e.getMessage());
                                }
                            }
                        }

                        // Evaluate achievements based on wait times
                        for (QueueHistoryAdapter.QueueHistoryItem item : historyList) {
                            evaluateWaitTimeAchievements(item.getWaitTime());
                        }

                        // Sort by servedTime (timestamp) - most recent first
                        historyList.sort((a, b) -> {
                            long dateA = a.getDate();
                            long dateB = b.getDate();
                            return Long.compare(dateB, dateA); // Descending order (newest first)
                        });

                        if (historyList.isEmpty()) {
                            noHistoryText.setVisibility(View.VISIBLE);
                            historyRecycler.setVisibility(View.GONE);
                        } else {
                            noHistoryText.setVisibility(View.GONE);
                            historyRecycler.setVisibility(View.VISIBLE);
                            historyAdapter.updateList(historyList);
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.e("QueueHistory", "Error loading history: " + error.getMessage());
                    }
                });
    }

    private void manualRefreshQueueStatus() {
        statusRefreshInProgress = true;
        if (refreshStatusBtn != null) {
            refreshStatusBtn.showLoading(true);
        }
        loadQueueStatus();
    }

    private void evaluateWaitTimeAchievements(long waitTimeMs) {
        if (waitTimeMs <= 0) return;
        if (waitTimeMs <= FASTEST_THRESHOLD_MS) {
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("waitTimeMs", waitTimeMs);
            unlockAchievement(AchievementDefinition.FASTEST_SERVICE, metadata);
        }
        if (waitTimeMs >= PATIENT_THRESHOLD_MS) {
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("waitTimeMs", waitTimeMs);
            unlockAchievement(AchievementDefinition.MOST_PATIENT, metadata);
        }
    }

    private void showClearHistoryDialog() {
        if (userName == null || userName.isEmpty()) {
            // Load userName first, then show dialog
            if (clearHistoryBtn != null) {
                clearHistoryBtn.showLoading(true);
            }
            if (userRef != null && userId != null) {
                userRef.child(userId).child("fullName").addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (clearHistoryBtn != null) {
                            clearHistoryBtn.showLoading(false);
                        }
                        userName = snapshot.getValue(String.class);
                        if (userName == null || userName.isEmpty()) {
                            userName = userId; // Fallback to userId
                        }
                        // Now show the dialog
                        new AlertDialog.Builder(StudentDashboardActivity.this)
                                .setTitle("Clear Queue History")
                                .setMessage("Clear all your queue history?")
                                .setPositiveButton("Clear", (dialog, which) -> clearStudentHistory())
                                .setNegativeButton("Cancel", null)
                                .show();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        if (clearHistoryBtn != null) {
                            clearHistoryBtn.showLoading(false);
                        }
                        userName = userId; // Fallback to userId
                        // Show dialog anyway
                        new AlertDialog.Builder(StudentDashboardActivity.this)
                                .setTitle("Clear Queue History")
                                .setMessage("Clear all your queue history?")
                                .setPositiveButton("Clear", (dialog, which) -> clearStudentHistory())
                                .setNegativeButton("Cancel", null)
                                .show();
                    }
                });
            } else {
                if (clearHistoryBtn != null) {
                    clearHistoryBtn.showLoading(false);
                }
                userName = userId; // Fallback
                new AlertDialog.Builder(this)
                        .setTitle("Clear Queue History")
                        .setMessage("Clear all your queue history?")
                        .setPositiveButton("Clear", (dialog, which) -> clearStudentHistory())
                        .setNegativeButton("Cancel", null)
                        .show();
            }
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Clear Queue History")
                .setMessage("Clear all your queue history?")
                .setPositiveButton("Clear", (dialog, which) -> clearStudentHistory())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void clearStudentHistory() {
        if (userId == null) {
            Toast.makeText(this, "User not authenticated", Toast.LENGTH_SHORT).show();
            return;
        }

        if (clearHistoryBtn != null) {
            clearHistoryBtn.showLoading(true);
        }

        // FIX: Ensure userName is loaded before clearing history
        if (userName == null || userName.isEmpty()) {
            // Load userName first
            if (userRef != null && userId != null) {
                userRef.child(userId).child("fullName").addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        userName = snapshot.getValue(String.class);
                        if (userName == null || userName.isEmpty()) {
                            userName = userId; // Fallback to userId
                        }
                        performHistoryClear();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        userName = userId; // Fallback to userId
                        performHistoryClear();
                    }
                });
            } else {
                userName = userId; // Fallback to userId
                performHistoryClear();
            }
        } else {
            performHistoryClear();
        }
    }
    
    private void performHistoryClear() {
        // FIX: Use Firebase Auth UID instead of userName for queueHistory
        // This ensures it matches the authenticated user
        String historyKey = userId; // Always use auth.uid
        DatabaseReference userHistoryRef = FirebaseDatabase.getInstance()
                .getReference("queueHistory").child(historyKey);

        Log.d("FirebaseDebug", "CLEAR_HISTORY - User: " + userId + ", userName: " + userName + ", Path: queueHistory/" + historyKey);

        // Check if history exists before deleting
        userHistoryRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    // History exists, delete the node
                    userHistoryRef.removeValue()
                            .addOnCompleteListener(task -> {
                                if (clearHistoryBtn != null) {
                                    clearHistoryBtn.showLoading(false);
                                }
                                if (task.isSuccessful()) {
                                    Toast.makeText(StudentDashboardActivity.this,
                                            "Queue history cleared", Toast.LENGTH_SHORT).show();
                                    // Reload history display
                                    loadQueueHistory();
                                } else {
                                    Exception e = task.getException();
                                    String errorMsg = "Failed to clear history";
                                    if (e != null) {
                                        errorMsg += ": " + e.getMessage();
                                        Log.e("FirebaseError", "CLEAR_HISTORY_DELETE_ERROR - Path: queueHistory/" + userId +
                                                ", Exception: " + e.getClass().getSimpleName() + ", Message: " + e.getMessage());
                                    }
                                    Toast.makeText(StudentDashboardActivity.this, errorMsg, Toast.LENGTH_LONG).show();
                                }
                            });
                } else {
                    // No history exists
                    if (clearHistoryBtn != null) {
                        clearHistoryBtn.showLoading(false);
                    }
                    Toast.makeText(StudentDashboardActivity.this,
                            "No history to clear", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (clearHistoryBtn != null) {
                    clearHistoryBtn.showLoading(false);
                }
                Log.e("FirebaseError", "CLEAR_HISTORY_ERROR - Path: queueHistory/" + userId +
                        ", Code: " + error.getCode() + ", Message: " + error.getMessage() +
                        ", Details: " + error.getDetails());
                Toast.makeText(StudentDashboardActivity.this,
                        "Failed to clear history: " + error.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void loadAchievements() {
        if (achievementsRef == null || userId == null) return;
        achievementsRef.child(userId).addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<AchievementItem> items = new ArrayList<>();
                earnedAchievementIds.clear();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    String id = ds.child("achievementId").getValue(String.class);
                    String name = ds.child("achievementName").getValue(String.class);
                    String description = ds.child("description").getValue(String.class);
                String icon = ds.child("icon").getValue(String.class);
                    Long dateEarned = ds.child("dateEarned").getValue(Long.class);
                    if (id == null || name == null || description == null || dateEarned == null) continue;
                    if (icon == null) icon = "🎖";
                    items.add(new AchievementItem(id, name, description, icon, dateEarned));
                    earnedAchievementIds.add(id);
                }
                achievementAdapter.updateItems(items);
                if (achievementsEmptyText != null) {
                    achievementsEmptyText.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e("Achievements", "Failed to load achievements: " + error.getMessage());
            }
        });
    }

    private void unlockAchievement(AchievementDefinition definition, Map<String, Object> metadata) {
        if (achievementsRef == null || userId == null || definition == null) return;
        if (earnedAchievementIds.contains(definition.id)) return;

        DatabaseReference achievementRef = achievementsRef.child(userId).child(definition.id);
        achievementRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    earnedAchievementIds.add(definition.id);
                    return;
                }
                Map<String, Object> payload = new HashMap<>();
                payload.put("achievementId", definition.id);
                payload.put("achievementName", definition.title);
                payload.put("description", definition.description);
                payload.put("icon", definition.icon);
                payload.put("dateEarned", System.currentTimeMillis());
                if (metadata != null && !metadata.isEmpty()) {
                    payload.put("metadata", metadata);
                }

                achievementRef.setValue(payload).addOnSuccessListener(unused -> {
                    earnedAchievementIds.add(definition.id);
                    showAchievementUnlockedToast(definition.title);
                }).addOnFailureListener(e ->
                        Log.e("Achievements", "Failed to save achievement: " + e.getMessage()));
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e("Achievements", "Failed to check achievement: " + error.getMessage());
            }
        });
    }

    private void showAchievementUnlockedToast(String title) {
        runOnUiThread(() -> Toast.makeText(
                StudentDashboardActivity.this,
                "🎉 Achievement Unlocked: " + title,
                Toast.LENGTH_LONG
        ).show());
    }

    private void handleFirstQueueAchievement(String department) {
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("department", department);
        unlockAchievement(AchievementDefinition.FIRST_QUEUE, metadata);
    }

    private void updateQueueStatusCard(QueueStatusDisplay info) {
        if (queueStatusContent == null) return;
        currentQueueStatusDisplay = info;

        if (info == null) {
            displayEmptyQueueStatus();
            lastKnownQueuePosition = -1;
            return;
        }

        if (queueStatusEmptyText != null) {
            queueStatusEmptyText.setVisibility(View.GONE);
        }

        String deptLabel = info.department != null ? info.department : "-";
        if (queueStatusDepartmentText != null) {
            queueStatusDepartmentText.setText("Department: " + deptLabel);
        }
        if (queueStatusLabelText != null) {
            queueStatusLabelText.setText("Status: " + formatStatusLabel(info.status));
            queueStatusLabelText.setTextColor(getStatusColor(info.status));
        }

        long now = System.currentTimeMillis();
        if (info.isWaiting()) {
            if (queueStatusPositionText != null) {
                queueStatusPositionText.setText("Position: calculating...");
            }
            if (queueStatusWaitText != null) {
                long waitDuration = info.joinTime != null ? now - info.joinTime : 0;
                queueStatusWaitText.setText("Time Waiting: " + formatDuration(waitDuration));
            }
            if (queueStatusUpdatedText != null) {
                queueStatusUpdatedText.setText("Last Updated: " + formatTimestamp(now));
            }
            fetchAndDisplayStatusPosition(info);
        } else {
            if (queueStatusPositionText != null) {
                queueStatusPositionText.setText("Position: —");
            }
            if (queueStatusWaitText != null) {
                long waitDuration = calculateWaitDuration(info);
                if (waitDuration >= 0) {
                    queueStatusWaitText.setText("Wait Time: " + formatDuration(waitDuration));
                } else {
                    queueStatusWaitText.setText("Wait Time: —");
                }
            }
            if (queueStatusUpdatedText != null) {
                queueStatusUpdatedText.setText("Completed: " + formatTimestamp(info.lastUpdated));
            }
            lastKnownQueuePosition = -1;
        }
        refreshChatButtonState();
    }

    private void displayEmptyQueueStatus() {
        if (queueStatusDepartmentText != null) {
            queueStatusDepartmentText.setText("Department: -");
        }
        if (queueStatusLabelText != null) {
            queueStatusLabelText.setText("Status: -");
            queueStatusLabelText.setTextColor(getStatusColor(null));
        }
        if (queueStatusPositionText != null) {
            queueStatusPositionText.setText("Position: -");
        }
        if (queueStatusWaitText != null) {
            queueStatusWaitText.setText("Wait Time: -");
        }
        if (queueStatusUpdatedText != null) {
            queueStatusUpdatedText.setText("Last Updated: -");
        }
        if (queueStatusEmptyText != null) {
            queueStatusEmptyText.setVisibility(View.VISIBLE);
        }
        refreshChatButtonState();
    }

    private boolean resolveStaffUnavailable(DataSnapshot chatSnapshot, String staffId) {
        if (chatSnapshot == null) {
            return staffId != null && staffId.startsWith("pending_");
        }
        DataSnapshot meta = chatSnapshot.child("_meta");
        Boolean unavailable = meta.child("staffUnavailable").getValue(Boolean.class);
        if (unavailable != null) {
            return unavailable;
        }
        return staffId != null && staffId.startsWith("pending_");
    }

    private void refreshChatButtonState() {
        if (chatBtn == null) {
            return;
        }
        chatBtn.setVisibility(View.VISIBLE);
        boolean hasQueue = currentQueueKey != null;
        chatBtn.setAlpha(hasQueue ? 1f : 0.6f);
    }

    private void openChat() {
        if (currentQueueKey == null || currentQueueStatusDisplay == null) {
            Toast.makeText(this, "No active queue", Toast.LENGTH_SHORT).show();
            return;
        }

        String department = currentQueueStatusDisplay.department;
        if (department == null || department.isEmpty()) {
            Toast.makeText(this, "Department not found", Toast.LENGTH_SHORT).show();
            return;
        }

        String queueId = currentQueueKey;
        DatabaseReference queueEntryRef = FirebaseDatabase.getInstance().getReference("queues").child(queueId);
        queueEntryRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String storedChatNode = snapshot.child("chatNode").getValue(String.class);
                if (storedChatNode != null && !storedChatNode.isEmpty()) {
                    loadChatFromNode(queueId, department, storedChatNode);
                } else {
                    attemptQueueChat(queueId, department);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                attemptQueueChat(queueId, department);
            }
        });
    }

    private void loadChatFromNode(String queueId, String department, String chatNode) {
        DatabaseReference chatNodeRef = FirebaseDatabase.getInstance().getReference("chats").child(chatNode);
        chatNodeRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    handleExistingChatSnapshot(queueId, department, chatNode, snapshot);
                } else {
                    attemptQueueChat(queueId, department);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                attemptQueueChat(queueId, department);
            }
        });
    }

    private void attemptQueueChat(String queueId, String department) {
        DatabaseReference queueChatRef = FirebaseDatabase.getInstance().getReference("chats").child(queueId);
        queueChatRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    handleExistingChatSnapshot(queueId, department, queueId, snapshot);
                } else {
                    attemptPendingChat(queueId, department);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                attemptPendingChat(queueId, department);
            }
        });
    }

    private void attemptPendingChat(String queueId, String department) {
        String pendingNode = buildPendingStaffId(department);
        DatabaseReference pendingRef = FirebaseDatabase.getInstance().getReference("chats").child(pendingNode);
        pendingRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                DataSnapshot meta = snapshot.child("_meta");
                String metaQueueId = meta.child("queueId").getValue(String.class);
                if (snapshot.exists() && metaQueueId != null && metaQueueId.equals(queueId)) {
                    handleExistingChatSnapshot(queueId, department, pendingNode, snapshot);
                } else {
                    assignStaffAndCreateChat(queueId, department);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                assignStaffAndCreateChat(queueId, department);
            }
        });
    }

    private void handleExistingChatSnapshot(String queueId,
                                            String department,
                                            String chatNode,
                                            @NonNull DataSnapshot snapshot) {
        String staffId = extractStaffIdFromChat(snapshot, department);
        String staffName = extractStaffNameFromChat(snapshot, department);
        boolean staffUnavailable = resolveStaffUnavailable(snapshot, staffId);
        persistChatNode(queueId, chatNode);
        launchChat(queueId, department, staffId, staffName, staffUnavailable, chatNode);
    }

    private void assignStaffAndCreateChat(String queueId, String department) {
        userRef.orderByChild("department").equalTo(department)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        String staffId = null;
                        String staffName = department + " Staff";
                        for (DataSnapshot ds : snapshot.getChildren()) {
                            String userType = ds.child("userType").getValue(String.class);
                            String role = ds.child("role").getValue(String.class);
                            if ("staff".equals(userType) || "staff".equals(role)) {
                                staffId = ds.getKey();
                                String name = ds.child("fullName").getValue(String.class);
                                if (name != null && !name.isEmpty()) {
                                    staffName = name;
                                }
                                break;
                            }
                        }

                        boolean staffUnavailable = false;
                        if (staffId == null) {
                            staffUnavailable = true;
                            staffId = buildPendingStaffId(department);
                            staffName = department + " Staff (Offline)";
                        }

                        String chatNode = staffUnavailable ? buildPendingStaffId(department) : queueId;
                        DatabaseReference chatRef = FirebaseDatabase.getInstance()
                                .getReference("chats")
                                .child(chatNode);
                        writeChatMetadata(chatRef, queueId, department, staffId, staffName, staffUnavailable);
                        persistChatNode(queueId, chatNode);
                        launchChat(queueId, department, staffId, staffName, staffUnavailable, chatNode);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        String staffId = buildPendingStaffId(department);
                        String staffName = department + " Staff";
                        String chatNode = buildPendingStaffId(department);
                        DatabaseReference chatRef = FirebaseDatabase.getInstance()
                                .getReference("chats")
                                .child(chatNode);
                        writeChatMetadata(chatRef, queueId, department, staffId, staffName, true);
                        persistChatNode(queueId, chatNode);
                        launchChat(queueId, department, staffId, staffName, true, chatNode);
                    }
                });
    }

    private void writeChatMetadata(DatabaseReference chatRef,
                                   String queueId,
                                   String department,
                                   String staffId,
                                   String staffName,
                                   boolean staffUnavailable) {
        if (chatRef == null) return;

        HashMap<String, Object> chatMeta = new HashMap<>();
        chatMeta.put("queueId", queueId);
        chatMeta.put("department", department);
        chatMeta.put("studentId", mAuth.getCurrentUser() != null ? mAuth.getCurrentUser().getUid() : "");
        chatMeta.put("staffId", staffId);
        chatMeta.put("staffName", staffName);
        chatMeta.put("staffUnavailable", staffUnavailable);
        chatMeta.put("createdAt", com.google.firebase.database.ServerValue.TIMESTAMP);

        chatRef.child("_meta").setValue(chatMeta);

        if (staffUnavailable) {
            DatabaseReference messageRef = chatRef.push();
            HashMap<String, Object> systemMessage = new HashMap<>();
            systemMessage.put("sender", "system");
            systemMessage.put("message", "Staff is currently unavailable but you can leave a message.");
            systemMessage.put("timestamp", com.google.firebase.database.ServerValue.TIMESTAMP);
            messageRef.setValue(systemMessage);
        }
    }

    private void persistChatNode(String queueId, String chatNode) {
        if (queueRef == null || queueId == null || queueId.isEmpty()
                || chatNode == null || chatNode.isEmpty()) {
            return;
        }
        queueRef.child(queueId).child("chatNode").setValue(chatNode);
    }

    private String extractStaffIdFromChat(DataSnapshot chatSnapshot, String department) {
        if (chatSnapshot == null) {
            return buildPendingStaffId(department);
        }
        DataSnapshot meta = chatSnapshot.child("_meta");
        String staffId = meta.child("staffId").getValue(String.class);
        if (staffId == null || staffId.isEmpty()) {
            return buildPendingStaffId(department);
        }
        return staffId;
    }

    private String extractStaffNameFromChat(DataSnapshot chatSnapshot, String department) {
        if (chatSnapshot == null) {
            return department + " Staff";
        }
        DataSnapshot meta = chatSnapshot.child("_meta");
        String staffName = meta.child("staffName").getValue(String.class);
        if (staffName == null || staffName.isEmpty()) {
            staffName = department + " Staff";
        }
        return staffName;
    }

    private void launchChat(String queueId,
                            String department,
                            String staffId,
                            String staffName,
                            boolean staffUnavailable,
                            String chatNodeId) {
        Intent intent = new Intent(StudentDashboardActivity.this, ChatActivity.class);
        intent.putExtra("queueId", queueId);
        intent.putExtra("department", department);
        intent.putExtra("otherPartyId", staffId);
        intent.putExtra("otherPartyName", staffName);
        intent.putExtra("userRole", "student");
        String resolvedChatNode = (chatNodeId != null && !chatNodeId.isEmpty())
                ? chatNodeId
                : (staffUnavailable ? buildPendingStaffId(department) : queueId);
        intent.putExtra("chatNodeId", resolvedChatNode);
        intent.putExtra("staffUnavailable", staffUnavailable);
        startActivity(intent);
    }

    private String buildPendingStaffId(String department) {
        String dept = department != null ? department : "staff";
        return "pending_" + dept.replace(" ", "_").toLowerCase();
    }

    private void fetchAndDisplayStatusPosition(QueueStatusDisplay info) {
        if (info == null || info.queueKey == null) return;
        calculateQueuePosition(info.department, info.queueKey, position -> runOnUiThread(() -> {
            if (currentQueueStatusDisplay == null || currentQueueStatusDisplay.queueKey == null
                    || !currentQueueStatusDisplay.queueKey.equals(info.queueKey)) {
                return;
            }
            if (queueStatusPositionText != null) {
                if (position > 0) {
                    queueStatusPositionText.setText("Position: #" + position);
                } else {
                    queueStatusPositionText.setText("Position: —");
                }
            }
            if (queueStatusWaitText != null) {
                if (position > 0) {
                    queueStatusWaitText.setText("Estimated Wait: " + formatEstimatedWaitText(position));
                }
            }
            if (queueStatusUpdatedText != null) {
                queueStatusUpdatedText.setText("Last Updated: " + formatTimestamp(System.currentTimeMillis()));
            }
            handlePositionUpdate(position, info.department);
        }));
    }

    private void calculateQueuePosition(String department, String queueKey, OnPositionResult callback) {
        if (department == null || queueKey == null) {
            callback.onResult(-1);
            return;
        }
        // Query queues root and filter by department
        queueRef.orderByChild("department").equalTo(department)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        List<DataSnapshot> waitingSnapshots = new ArrayList<>();
                        for (DataSnapshot ds : snapshot.getChildren()) {
                            QueueItem item = ds.getValue(QueueItem.class);
                            if (item != null && "Waiting".equals(item.getStatus())) {
                                waitingSnapshots.add(ds);
                            }
                        }

                        waitingSnapshots.sort((a, b) -> {
                            QueueItem itemA = a.getValue(QueueItem.class);
                            QueueItem itemB = b.getValue(QueueItem.class);
                            long joinA = itemA != null && itemA.getJoinTime() != null ? itemA.getJoinTime() : Long.MAX_VALUE;
                            long joinB = itemB != null && itemB.getJoinTime() != null ? itemB.getJoinTime() : Long.MAX_VALUE;
                            return Long.compare(joinA, joinB);
                        });

                        int position = -1;
                        for (int i = 0; i < waitingSnapshots.size(); i++) {
                            DataSnapshot ds = waitingSnapshots.get(i);
                            if (queueKey.equals(ds.getKey())) {
                                position = i + 1;
                                break;
                            }
                        }
                        callback.onResult(position);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.e("QueuePosition", "Error calculating queue position: " + error.getMessage());
                        callback.onResult(-1);
                    }
                });
    }

    private void handlePositionUpdate(int position, String department) {
        if (position <= 0) {
            return;
        }
        if (lastKnownQueuePosition != -1 && position != lastKnownQueuePosition) {
            String dept = department != null ? department : "queue";
            showStatusToast("🔄 Position changed to #" + position + " in " + dept);
        }
        lastKnownQueuePosition = position;
    }

    private String formatStatusLabel(String status) {
        if (status == null) return "—";
        switch (status.toLowerCase(Locale.getDefault())) {
            case "waiting":
                return "🟡 Waiting";
            case "served":
                return "🟢 Served";
            case "rejected":
                return "🔴 Rejected";
            case "left":
                return "⚫ Left";
            default:
                return status;
        }
    }

    private int getStatusColor(String status) {
        if (status == null) {
            return ContextCompat.getColor(this, android.R.color.darker_gray);
        }
        switch (status.toLowerCase(Locale.getDefault())) {
            case "waiting":
                return ContextCompat.getColor(this, R.color.warning);
            case "served":
                return ContextCompat.getColor(this, R.color.success);
            case "rejected":
                return ContextCompat.getColor(this, R.color.error);
            case "left":
                return ContextCompat.getColor(this, android.R.color.darker_gray);
            default:
                return ContextCompat.getColor(this, android.R.color.darker_gray);
        }
    }

    private long calculateWaitDuration(QueueStatusDisplay info) {
        if (info == null || info.joinTime == null) return -1;
        if (info.servedTime != null) {
            return info.servedTime - info.joinTime;
        }
        return System.currentTimeMillis() - info.joinTime;
    }

    private String formatDuration(long millis) {
        if (millis < 0) return "—";
        long minutes = millis / 60000;
        long seconds = (millis % 60000) / 1000;
        if (minutes > 0) {
            return minutes + " min " + seconds + " sec";
        }
        return seconds + " sec";
    }

    private String formatTimestamp(long timestamp) {
        SimpleDateFormat sdf = new SimpleDateFormat("MMM dd, h:mm a", Locale.getDefault());
        return sdf.format(new Date(timestamp));
    }

    private String formatEstimatedWaitText(int position) {
        int estimateMinutes = Math.max(position - 1, 0) * 5 + 5;
        return "~" + estimateMinutes + " min";
    }

    private boolean isCompletedStatus(String status) {
        if (status == null) return false;
        switch (status.toLowerCase(Locale.getDefault())) {
            case "served":
            case "rejected":
            case "left":
            case "completed":
                return true;
            default:
                return false;
        }
    }

    private void showStatusToast(String message) {
        runOnUiThread(() -> Toast.makeText(StudentDashboardActivity.this, message, Toast.LENGTH_LONG).show());
    }

    private String getStatusDepartmentLabel() {
        if (currentQueueStatusDisplay != null && currentQueueStatusDisplay.department != null) {
            return currentQueueStatusDisplay.department;
        }
        if (selectedDepartment != null && !selectedDepartment.isEmpty()) {
            return selectedDepartment;
        }
        return "queue";
    }

    private interface OnPositionResult {
        void onResult(int position);
    }

    private static class QueueStatusDisplay {
        final String queueKey;
        final String department;
        final String status;
        final Long joinTime;
        final Long servedTime;
        final long lastUpdated;

        QueueStatusDisplay(String queueKey, String department, String status, Long joinTime, Long servedTime, long lastUpdated) {
            this.queueKey = queueKey;
            this.department = department;
            this.status = status;
            this.joinTime = joinTime;
            this.servedTime = servedTime;
            this.lastUpdated = lastUpdated;
        }

        boolean isWaiting() {
            return "Waiting".equalsIgnoreCase(status);
        }
    }


    private void clearUserData() {
        // Clear Remember Me data
        SharedPreferences prefs = getSharedPreferences("WaitSmartPrefs", Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        editor.clear();
        editor.apply();
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    private static class AchievementDefinition {
        final String id;
        final String title;
        final String description;
        final String icon;

        AchievementDefinition(String id, String title, String description, String icon) {
            this.id = id;
            this.title = title;
            this.description = description;
            this.icon = icon;
        }

        static final AchievementDefinition FIRST_QUEUE = new AchievementDefinition(
                "first_queue",
                "First Time in Queue!",
                "Joined your very first queue.",
                "🌟"
        );

        static final AchievementDefinition FASTEST_SERVICE = new AchievementDefinition(
                "fastest_service",
                "Fastest Service",
                "Got served in under 5 minutes.",
                "⚡"
        );

        static final AchievementDefinition MOST_PATIENT = new AchievementDefinition(
                "most_patient",
                "Most Patient",
                "Waited more than 45 minutes.",
                "⏳"
        );
    }
}
