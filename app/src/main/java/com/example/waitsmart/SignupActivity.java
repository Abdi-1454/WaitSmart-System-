package com.example.waitsmart;

import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.waitsmart.ui.LoadingButton;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.HashMap;

public class SignupActivity extends AppCompatActivity {

    private EditText fullNameInput, regOrStaffInput, phoneInput, emailInput, passwordInput;
    private TextView userTypeText, regOrStaffLabel;
    private TextInputLayout regOrStaffInputLayout;
    private LoadingButton signupBtn, btnBack;
    private Spinner departmentSpinner;
    private TextView switchToStaff;
    private boolean isPasswordVisible = false;

    private String userType;

    private FirebaseAuth mAuth;
    private DatabaseReference databaseRef;
    private DatabaseReference admissionRef;
    private DatabaseReference staffRef;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_signup);

        // Initialize UI elements
        fullNameInput = findViewById(R.id.fullNameInput);
        regOrStaffInput = findViewById(R.id.regOrStaffInput);
        regOrStaffInputLayout = findViewById(R.id.regOrStaffInputLayout);
        regOrStaffLabel = findViewById(R.id.regOrStaffLabel);
        phoneInput = findViewById(R.id.phoneInput);
        emailInput = findViewById(R.id.emailInput);
        passwordInput = findViewById(R.id.passwordInput);
        signupBtn = findViewById(R.id.signupBtn);
        userTypeText = findViewById(R.id.userTypeText);
        departmentSpinner = findViewById(R.id.departmentSpinner);

        // Back button
        btnBack = findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> {
            btnBack.showLoading(true);
            btnBack.showLoading(false);
            finish();
        });

        // Firebase setup
        mAuth = FirebaseAuth.getInstance();
        databaseRef = FirebaseDatabase.getInstance().getReference("users");
        admissionRef = FirebaseDatabase.getInstance().getReference("admissionNumbers");
        staffRef = FirebaseDatabase.getInstance().getReference("staffNumbers");

        // Get user type from intent
        userType = getIntent().getStringExtra("USER_TYPE");
        if (userType == null) userType = "Student";
        userTypeText.setText("Signing up as: " + userType);
        
        // Update subtitle to be consistent
        TextView signupSubtitle = findViewById(R.id.signupSubtitle);
        if (signupSubtitle != null) {
            signupSubtitle.setText(getString(R.string.signup_subtitle));
        }

        // Switch link - dynamically set based on user type
        switchToStaff = findViewById(R.id.tvSwitchToStaff);
        if (userType.equalsIgnoreCase("Student")) {
            switchToStaff.setText(getString(R.string.switch_to_staff));
            switchToStaff.setOnClickListener(v -> {
                Intent intent = new Intent(SignupActivity.this, SignupActivity.class);
                intent.putExtra("USER_TYPE", "Staff");
                startActivity(intent);
                finish();
            });
        } else {
            switchToStaff.setText(getString(R.string.switch_to_student));
            switchToStaff.setOnClickListener(v -> {
                Intent intent = new Intent(SignupActivity.this, SignupActivity.class);
                intent.putExtra("USER_TYPE", "Student");
                startActivity(intent);
                finish();
            });
        }

        // Departments list
        String[] departments = {"AEDT", "ICT", "Student Finance", "Library", "Admission Office"};
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, departments);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        departmentSpinner.setAdapter(adapter);

        // Update label and placeholder dynamically
        if (userType.equalsIgnoreCase("Student")) {
            regOrStaffLabel.setText(getString(R.string.admission_number_label));
            regOrStaffInputLayout.setHint(getString(R.string.admission_number_hint));
        } else {
            regOrStaffLabel.setText(getString(R.string.staff_number_label));
            regOrStaffInputLayout.setHint(getString(R.string.staff_number_hint));
        }
        
        // Setup password visibility toggle
        setupPasswordVisibilityToggle();

        // Signup button click
        signupBtn.setOnClickListener(v -> {
            signupBtn.showLoading(true);
            String fullName = fullNameInput.getText().toString().trim();
            String regOrStaff = regOrStaffInput.getText().toString().trim();
            String phone = phoneInput.getText().toString().trim();
            String email = emailInput.getText().toString().trim();
            String password = passwordInput.getText().toString().trim();
            String department = departmentSpinner.getSelectedItem().toString();

            if (fullName.isEmpty() || regOrStaff.isEmpty() || phone.isEmpty() || email.isEmpty() || password.isEmpty()) {
                Toast.makeText(this, "Please fill all fields", Toast.LENGTH_SHORT).show();
                signupBtn.showLoading(false);
                return;
            }

            // Validate staff/admission number format
            if (userType.equalsIgnoreCase("Staff")) {
                if (!isValidStaffNumber(regOrStaff)) {
                    Toast.makeText(this, "Please enter a valid staff number", Toast.LENGTH_SHORT).show();
                    signupBtn.showLoading(false);
                    return;
                }
            } else {
                if (!isValidAdmissionNumber(regOrStaff)) {
                    Toast.makeText(this, "Please enter a valid admission number", Toast.LENGTH_SHORT).show();
                    signupBtn.showLoading(false);
                    return;
                }
            }

            // Check for duplicate staff/admission number
            checkDuplicateNumber(regOrStaff, userType, () -> {
                // Create Firebase user
                mAuth.createUserWithEmailAndPassword(email, password)
                        .addOnCompleteListener(task -> {
                            if (task.isSuccessful()) {
                                String uid = mAuth.getCurrentUser().getUid();
                                DatabaseReference usersRef = FirebaseDatabase.getInstance().getReference("users").child(uid);

                                // Prepare data to store
                                HashMap<String, Object> userMap = new HashMap<>();
                                userMap.put("fullName", fullName);
                                userMap.put("name", fullName); // Also add "name" field as per requirements
                                userMap.put("phone", phone);
                                userMap.put("email", email);
                                userMap.put("userType", userType.toLowerCase());
                                userMap.put("department", department);
                                
                                // Add role field for Firebase rules (required: /users/{uid}/role)
                                String role = userType.equalsIgnoreCase("Student") ? "student" : "staff";
                                userMap.put("role", role);

                                if (userType.equalsIgnoreCase("Student")) {
                                    userMap.put("admissionNumber", regOrStaff);
                                } else {
                                    userMap.put("staffNumber", regOrStaff);
                                }

                                // Save in database - use updateChildren to ensure role is written
                                usersRef.updateChildren(userMap)
                                        .addOnCompleteListener(dbTask -> {
                                            if (dbTask.isSuccessful()) {
                                                saveRegistrationNumberReference(regOrStaff, userType);
                                            } else {
                                                Toast.makeText(SignupActivity.this, "Database error: " + dbTask.getException().getMessage(), Toast.LENGTH_LONG).show();
                                                signupBtn.showLoading(false);
                                            }
                                        });

                            } else {
                                Toast.makeText(SignupActivity.this, "Signup failed: " + task.getException().getMessage(), Toast.LENGTH_LONG).show();
                                signupBtn.showLoading(false);
                            }
                        });
            });
        });
    }

    private void handleEmailVerificationFlow() {
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser != null) {
            currentUser.sendEmailVerification().addOnCompleteListener(emailTask -> {
                if (emailTask.isSuccessful()) {
                    Toast.makeText(SignupActivity.this,
                            "A verification code has been sent to your email. Please verify before logging in.",
                            Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(SignupActivity.this,
                            "Signup successful but failed to send verification email. Please check your inbox later.",
                            Toast.LENGTH_LONG).show();
                }
                FirebaseAuth.getInstance().signOut();
                signupBtn.showLoading(false);
                Intent intent = new Intent(SignupActivity.this, LoginActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
                finish();
            });
        } else {
            Toast.makeText(SignupActivity.this,
                    "Signup successful! Please verify your email before logging in.",
                    Toast.LENGTH_LONG).show();
            FirebaseAuth.getInstance().signOut();
            signupBtn.showLoading(false);
            startActivity(new Intent(SignupActivity.this, LoginActivity.class));
            finish();
        }
    }

    // Validation methods
    private boolean isValidStaffNumber(String staffNumber) {
        // Accept formats like: S001, S002, S120, 1001, 2005, or alphanumeric with slashes/hyphens
        if (staffNumber == null || staffNumber.length() < 2) {
            return false;
        }
        // Allow: S followed by digits (S001), pure digits (1001), or alphanumeric with slashes/hyphens
        return staffNumber.matches("^[Ss]\\d+$")                    // S001, S002, S120
                || staffNumber.matches("^\\d+$")                    // 1001, 2005
                || staffNumber.matches("^[A-Za-z0-9/\\-_]+$");      // ICT/123, STAFF-01
    }

    private boolean isValidAdmissionNumber(String admissionNumber) {
        // Accept formats like: BSCS/2023/50xxx, BED/2022/30xxx, BSN/2021/20xxx
        // Pattern: <PROGRAM>/<YEAR>/<NUMBER> or any alphanumeric with slashes/hyphens
        if (admissionNumber == null || admissionNumber.length() < 3) {
            return false;
        }
        // Allow: PROGRAM/YEAR/NUMBER format or any alphanumeric with slashes/hyphens
        return admissionNumber.matches("^[A-Za-z]+/\\d{4}/\\d+$")   // BSCS/2023/50123
                || admissionNumber.matches("^[A-Za-z0-9/\\-_]+$");  // ADM-2023-001
    }

    // Encode number for Firebase key (Firebase keys cannot contain . $ # [ ] /)
    private String encodeForFirebaseKey(String number) {
        if (number == null) return "";
        return number.replace("/", "___")
                     .replace(".", "_dot_")
                     .replace("$", "_dollar_")
                     .replace("#", "_hash_")
                     .replace("[", "_lb_")
                     .replace("]", "_rb_");
    }

    // Check for duplicate staff/admission number
    private void checkDuplicateNumber(String number, String userType, Runnable onSuccess) {
        DatabaseReference targetRef = userType.equalsIgnoreCase("Student") ? admissionRef : staffRef;
        String numberType = userType.equalsIgnoreCase("Student") ? "admission number" : "staff number";

        if (targetRef == null) {
            showInvalidRegistrationMessage();
            signupBtn.showLoading(false);
            return;
        }

        // Encode the number for safe Firebase key usage
        String encodedNumber = encodeForFirebaseKey(number);

        targetRef.child(encodedNumber).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    Toast.makeText(SignupActivity.this, "This " + numberType + " is already registered", Toast.LENGTH_LONG).show();
                    signupBtn.showLoading(false);
                } else {
                    onSuccess.run();
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                // Don't block signup on database read error - proceed with signup
                onSuccess.run();
            }
        });
    }

    private void saveRegistrationNumberReference(String number, String userType) {
        DatabaseReference targetRef = userType.equalsIgnoreCase("Student") ? admissionRef : staffRef;
        if (targetRef == null) {
            // If ref is null, still complete signup - don't block
            handleEmailVerificationFlow();
            return;
        }

        // Encode the number for safe Firebase key usage
        String encodedNumber = encodeForFirebaseKey(number);

        targetRef.child(encodedNumber).setValue(true).addOnCompleteListener(task -> {
            // Complete signup regardless of whether this secondary write succeeds
            handleEmailVerificationFlow();
        });
    }

    private void showInvalidRegistrationMessage() {
        Toast.makeText(SignupActivity.this, "Invalid registration number", Toast.LENGTH_LONG).show();
    }
    
    private void setupPasswordVisibilityToggle() {
        // Set initial icon (eye icon when password is hidden)
        Drawable eyeIcon = ContextCompat.getDrawable(this, R.drawable.ic_eye);
        if (eyeIcon != null) {
            eyeIcon.setBounds(0, 0, eyeIcon.getIntrinsicWidth(), eyeIcon.getIntrinsicHeight());
            passwordInput.setCompoundDrawablesWithIntrinsicBounds(null, null, eyeIcon, null);
            passwordInput.setCompoundDrawablePadding(16);
        }
        
        // Add click listener to toggle password visibility
        passwordInput.setOnTouchListener((v, event) -> {
            final int DRAWABLE_RIGHT = 2;
            Drawable[] drawables = passwordInput.getCompoundDrawables();
            if (drawables[DRAWABLE_RIGHT] != null) {
                if (event.getAction() == android.view.MotionEvent.ACTION_UP) {
                    if (event.getRawX() >= (passwordInput.getRight() - drawables[DRAWABLE_RIGHT].getBounds().width() - 16)) {
                        togglePasswordVisibility();
                        return true;
                    }
                }
            }
            return false;
        });
    }
    
    private void togglePasswordVisibility() {
        // Save cursor position
        int selection = passwordInput.getSelectionEnd();
        if (selection < 0) {
            selection = passwordInput.getText().length();
        }
        
        if (isPasswordVisible) {
            // Hide password
            passwordInput.setTransformationMethod(PasswordTransformationMethod.getInstance());
            Drawable eyeIcon = ContextCompat.getDrawable(this, R.drawable.ic_eye);
            if (eyeIcon != null) {
                eyeIcon.setBounds(0, 0, eyeIcon.getIntrinsicWidth(), eyeIcon.getIntrinsicHeight());
                passwordInput.setCompoundDrawablesWithIntrinsicBounds(null, null, eyeIcon, null);
            }
            isPasswordVisible = false;
        } else {
            // Show password
            passwordInput.setTransformationMethod(HideReturnsTransformationMethod.getInstance());
            Drawable eyeOffIcon = ContextCompat.getDrawable(this, R.drawable.ic_eye_off);
            if (eyeOffIcon != null) {
                eyeOffIcon.setBounds(0, 0, eyeOffIcon.getIntrinsicWidth(), eyeOffIcon.getIntrinsicHeight());
                passwordInput.setCompoundDrawablesWithIntrinsicBounds(null, null, eyeOffIcon, null);
            }
            isPasswordVisible = true;
        }
        
        // Keep cursor at the saved position
        if (selection >= 0 && selection <= passwordInput.getText().length()) {
            passwordInput.setSelection(selection);
        } else {
            passwordInput.setSelection(passwordInput.getText().length());
        }
    }
}