package com.example.waitsmart;

import android.content.Intent;
import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.waitsmart.ui.LoadingButton;
import com.google.firebase.auth.FirebaseAuth;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class DepartmentSelectionActivity extends AppCompatActivity {

    private Spinner departmentSpinner;
    private LoadingButton confirmBtn;
    private TextView promptText;
    
    private FirebaseAuth mAuth;
    private String userId;
    private List<String> availableDepartments;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_department_selection);

        departmentSpinner = findViewById(R.id.departmentSpinner);
        confirmBtn = findViewById(R.id.confirmBtn);
        promptText = findViewById(R.id.promptText);

        mAuth = FirebaseAuth.getInstance();
        userId = mAuth.getCurrentUser() != null ? mAuth.getCurrentUser().getUid() : null;
        
        if (userId == null) {
            Toast.makeText(this, "No user logged in. Redirecting...", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

        // Load all available departments
        loadStaffDepartments();
        
        confirmBtn.setOnClickListener(v -> {
            confirmBtn.showLoading(true);
            String selectedDept = departmentSpinner.getSelectedItem().toString();
            if (selectedDept != null && !selectedDept.isEmpty()) {
                Intent intent = new Intent(DepartmentSelectionActivity.this, StaffDashboardActivity.class);
                intent.putExtra("SELECTED_DEPARTMENT", selectedDept);
                // Pass role from login if available
                String role = getIntent().getStringExtra("USER_ROLE");
                if (role != null) {
                    intent.putExtra("USER_ROLE", role);
                }
                startActivity(intent);
                confirmBtn.showLoading(false);
                finish();
            } else {
                Toast.makeText(this, "Please select a department", Toast.LENGTH_SHORT).show();
                confirmBtn.showLoading(false);
            }
        });
    }

    private void loadStaffDepartments() {
        // Always show all available departments for staff to choose from
        availableDepartments = new ArrayList<>(Arrays.asList(
            "AEDT", "ICT", "Student Finance", "Library", "Admission Office"
        ));
        
        // Setup spinner with all departments
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
            DepartmentSelectionActivity.this,
            android.R.layout.simple_spinner_item,
            availableDepartments
        );
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        departmentSpinner.setAdapter(adapter);
    }
}

