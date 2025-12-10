package com.example.waitsmart;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.waitsmart.ui.LoadingButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.HashMap;
import java.util.Map;

public class LoginActivity extends AppCompatActivity {

    private EditText emailInput, passwordInput;
    private LoadingButton loginBtn;
    private TextView signupText, loginTitle, forgotPasswordText;
    private Spinner userTypeSpinner;
    private MaterialCheckBox rememberMeCheckbox;
    private boolean isPasswordVisible = false;

    private FirebaseAuth mAuth;
    private DatabaseReference databaseRef;

    private String selectedUserType = "student"; // default

    private static final String PREFS_NAME = "WaitSmartPrefs";
    private static final String KEY_REMEMBER_ME = "rememberMe";
    private static final String KEY_SAVED_EMAIL = "savedEmail";
    private static final String KEY_SAVED_PASSWORD = "savedPassword";
    private static final String KEY_SAVED_USER_TYPE = "savedUserType";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        // Initialize UI elements
        emailInput = findViewById(R.id.emailInput);
        passwordInput = findViewById(R.id.passwordInput);
        loginBtn = findViewById(R.id.loginBtn);
        signupText = findViewById(R.id.signupText);
        loginTitle = findViewById(R.id.loginTitle);
        userTypeSpinner = findViewById(R.id.userTypeSpinner);
        rememberMeCheckbox = findViewById(R.id.rememberMeCheckbox);
        forgotPasswordText = findViewById(R.id.forgotPasswordText);

        // Setup password visibility toggle
        setupPasswordVisibilityToggle();

        // Set up spinner adapter
        ArrayAdapter<CharSequence> adapter = ArrayAdapter.createFromResource(this,
                R.array.user_types, android.R.layout.simple_spinner_item);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        userTypeSpinner.setAdapter(adapter);

        // Firebase setup
        mAuth = FirebaseAuth.getInstance();
        databaseRef = FirebaseDatabase.getInstance().getReference("users");

        // Load saved credentials if Remember Me was checked
        loadSavedCredentials();

        // Check if user is already logged in (auto-login)
        checkAutoLogin();

        // Spinner listener to update title
        userTypeSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                selectedUserType = parent.getItemAtPosition(position).toString().toLowerCase();
                loginTitle.setText("Login as " + selectedUserType);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });

        // Login button click
        loginBtn.setOnClickListener(v -> {
            loginBtn.showLoading(true);
            String email = emailInput.getText().toString().trim();
            String password = passwordInput.getText().toString().trim();

            if(email.isEmpty() || password.isEmpty()){
                Toast.makeText(this, "Please fill all fields", Toast.LENGTH_SHORT).show();
                loginBtn.showLoading(false);
                return;
            }

            // Authenticate user with Firebase Auth
            mAuth.signInWithEmailAndPassword(email, password)
                    .addOnCompleteListener(task -> {
                        if(task.isSuccessful()){
                            FirebaseUser firebaseUser = mAuth.getCurrentUser();
                            if (firebaseUser != null && !firebaseUser.isEmailVerified()) {
                                Toast.makeText(this, "Please verify your email to continue.", Toast.LENGTH_LONG).show();
                                loginBtn.showLoading(false);
                                startActivity(new Intent(LoginActivity.this, VerifyEmailActivity.class));
                                return;
                            }
                            String userId = mAuth.getCurrentUser().getUid();

                            // VERIFY USER ROLE ON LOGIN - Immediately after login, fetch user role from /users/{uid}/role
                            DatabaseReference userRoleRef = FirebaseDatabase.getInstance().getReference("users").child(userId).child("role");
                            userRoleRef.addListenerForSingleValueEvent(new ValueEventListener() {
                                @Override
                                public void onDataChange(DataSnapshot roleSnapshot) {
                                    String role = roleSnapshot.getValue(String.class);
                                    
                                    // If missing, create it automatically
                                    if (role == null || role.isEmpty()) {
                                        // Determine role from userType
                                        String defaultRole = selectedUserType.equals("staff") ? "staff" : "student";
                                        DatabaseReference u = FirebaseDatabase.getInstance().getReference("users").child(userId);
                                        u.child("role").setValue(defaultRole)
                                                .addOnCompleteListener(roleTask -> {
                                                    if (roleTask.isSuccessful()) {
                                                        Log.d("DEBUG", "Role created: " + defaultRole + " for user: " + userId);
                                                        // Store role in global Application class
                                                        if (MyApp.getInstance() != null) {
                                                            MyApp.getInstance().setCurrentUserRole(defaultRole);
                                                        }
                                                        Log.d("DEBUG_ROLE", "Role = " + defaultRole);
                                                        proceedWithLogin(userId, defaultRole);
                                                    } else {
                                                        Log.e("DEBUG", "Failed to create role: " + (roleTask.getException() != null ? roleTask.getException().getMessage() : "Unknown"));
                                                        // Store role in global Application class even if creation failed
                                                        if (MyApp.getInstance() != null) {
                                                            MyApp.getInstance().setCurrentUserRole(defaultRole);
                                                        }
                                                        Log.d("DEBUG_ROLE", "Role = " + defaultRole);
                                                        proceedWithLogin(userId, defaultRole); // Proceed anyway
                                                    }
                                                });
                                    } else {
                                        // Role exists, proceed with login
                                        Log.d("DEBUG", "Role found: " + role + " for user: " + userId);
                                        // Store role in global Application class
                                        if (MyApp.getInstance() != null) {
                                            MyApp.getInstance().setCurrentUserRole(role);
                                        }
                                        Log.d("DEBUG_ROLE", "Role = " + role);
                                        proceedWithLogin(userId, role);
                                    }
                                }

                                @Override
                                public void onCancelled(DatabaseError error) {
                                    Log.e("DEBUG", "Error fetching role: " + error.getMessage());
                                    // Proceed with default role
                                    String defaultRole = selectedUserType.equals("staff") ? "staff" : "student";
                                    // Store role in global Application class
                                    if (MyApp.getInstance() != null) {
                                        MyApp.getInstance().setCurrentUserRole(defaultRole);
                                    }
                                    Log.d("DEBUG_ROLE", "Role = " + defaultRole);
                                    proceedWithLogin(userId, defaultRole);
                                }
                            });

                        } else {
                            Toast.makeText(LoginActivity.this, "Login failed: " + task.getException().getMessage(), Toast.LENGTH_LONG).show();
                            loginBtn.showLoading(false);
                        }
                    });
        });

        // Signup link click
        signupText.setOnClickListener(v -> {
            Intent intent = new Intent(LoginActivity.this, SignupActivity.class);
            intent.putExtra("USER_TYPE", selectedUserType);
            startActivity(intent);
        });

        // Forgot Password link click
        forgotPasswordText.setOnClickListener(v -> showForgotPasswordDialog());
    }

    private void proceedWithLogin(String userId, String userRole) {
        // CRITICAL: Always use Firebase Auth UID (userId) - not custom keys
        // Verify user exists at users/{auth.uid}, create if missing
        databaseRef.child(userId).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                if(snapshot.exists()){
                    String dbUserType = snapshot.child("userType").getValue(String.class);
                    String dbRole = snapshot.child("role").getValue(String.class);
                    String dbDepartment = snapshot.child("department").getValue(String.class);

                    // Ensure all required fields exist
                    HashMap<String, Object> updates = new HashMap<>();
                    boolean needsUpdate = false;
                    
                    if (dbUserType == null || dbUserType.isEmpty()) {
                        updates.put("userType", userRole != null ? userRole : selectedUserType);
                        needsUpdate = true;
                    }
                    if (dbRole == null || dbRole.isEmpty()) {
                        updates.put("role", userRole != null ? userRole : selectedUserType);
                        needsUpdate = true;
                    }
                    if (dbDepartment == null || dbDepartment.isEmpty()) {
                        // Department missing - set a default or let user set it later
                        // Don't block login for missing department
                        if (selectedUserType.equals("staff")) {
                            // Staff needs department - set a default
                            snapshot.getRef().child("department").setValue("ICT");
                        }
                    }
                    
                    if (needsUpdate) {
                        snapshot.getRef().updateChildren(updates);
                    }
                    
                    dbUserType = snapshot.child("userType").getValue(String.class);

                    boolean isAdminLoggingAsStaff = "admin".equalsIgnoreCase(dbUserType) && "staff".equalsIgnoreCase(selectedUserType);
                    if(dbUserType != null && (dbUserType.equalsIgnoreCase(selectedUserType) || isAdminLoggingAsStaff)){
                        // Save credentials if Remember Me is checked
                        if(rememberMeCheckbox.isChecked()){
                            saveCredentials(emailInput.getText().toString().trim(), passwordInput.getText().toString().trim(), selectedUserType);
                        } else {
                            clearSavedCredentials();
                        }

                        // Pass role to dashboard via intent
                        Intent intent;
                        if(selectedUserType.equals("student")){
                            intent = new Intent(LoginActivity.this, StudentDashboardActivity.class);
                            Toast.makeText(LoginActivity.this, "Welcome Student!", Toast.LENGTH_SHORT).show();
                        } else {
                            // For staff, show department selection
                            intent = new Intent(LoginActivity.this, DepartmentSelectionActivity.class);
                            intent.putExtra("USER_ROLE", userRole); // Pass role to next activity
                            Toast.makeText(LoginActivity.this, "Welcome Staff! Please select department.", Toast.LENGTH_SHORT).show();
                        }
                        intent.putExtra("USER_ROLE", userRole); // Pass role to dashboard
                        startActivity(intent);
                        loginBtn.showLoading(false);
                        finish();
                    } else {
                        mAuth.signOut();
                        String actualRole = dbUserType != null ? dbUserType : (userRole != null ? userRole : "unknown");
                        Toast.makeText(LoginActivity.this,
                                "Please select " + actualRole + " role to login!",
                                Toast.LENGTH_LONG).show();
                        loginBtn.showLoading(false);
                    }
                } else {
                    // User doesn't exist at users/{auth.uid} - create new user immediately (fast)
                    // Migration from old keys can happen in background, but don't block login
                    createNewUserAtAuthUid(userId, emailInput.getText().toString().trim(), userRole);
                    // Also try quick migration in background (non-blocking)
                    quickMigrationCheck(userId, emailInput.getText().toString().trim(), userRole);
                }
            }

            @Override
            public void onCancelled(DatabaseError error) {
                Toast.makeText(LoginActivity.this, "Database error: " + error.getMessage(), Toast.LENGTH_LONG).show();
                loginBtn.showLoading(false);
            }
        });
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

    private void showForgotPasswordDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Reset Password");

        // Create a LinearLayout to hold the input
        android.widget.LinearLayout layout = new android.widget.LinearLayout(this);
        layout.setOrientation(android.widget.LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 24);

        // Create TextInputLayout
        TextInputLayout emailLayout = new TextInputLayout(this, null, com.google.android.material.R.attr.textInputStyle);
        emailLayout.setHint("Enter your email");
        emailLayout.setBoxStrokeColor(getResources().getColor(R.color.primary, null));

        // Create TextInputEditText
        TextInputEditText emailEditText = new TextInputEditText(this);
        emailEditText.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        emailEditText.setHint("Email");
        emailEditText.setPadding(16, 16, 16, 16);
        emailLayout.addView(emailEditText);
        emailLayout.setPadding(0, 0, 0, 16);

        layout.addView(emailLayout);

        builder.setView(layout);
        builder.setMessage("We'll send you a password reset link to your email.");

        builder.setPositiveButton("Send", (dialog, which) -> {
            String email = emailEditText.getText().toString().trim();
            if (email.isEmpty()) {
                Toast.makeText(this, "Please enter your email", Toast.LENGTH_SHORT).show();
                return;
            }

            // Send password reset email
            mAuth.sendPasswordResetEmail(email)
                    .addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            Toast.makeText(this, "Password reset email sent! Check your inbox.", Toast.LENGTH_LONG).show();
                        } else {
                            String errorMsg = task.getException() != null ? task.getException().getMessage() : "Unknown error";
                            Toast.makeText(this, "Failed to send reset email: " + errorMsg, Toast.LENGTH_LONG).show();
                        }
                    });
        });

        builder.setNegativeButton("Cancel", null);
        builder.show();
    }

    private void saveCredentials(String email, String password, String userType) {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        editor.putBoolean(KEY_REMEMBER_ME, true);
        editor.putString(KEY_SAVED_EMAIL, email);
        editor.putString(KEY_SAVED_PASSWORD, password);
        editor.putString(KEY_SAVED_USER_TYPE, userType);
        editor.apply();
    }

    private void clearSavedCredentials() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        editor.putBoolean(KEY_REMEMBER_ME, false);
        editor.remove(KEY_SAVED_EMAIL);
        editor.remove(KEY_SAVED_PASSWORD);
        editor.remove(KEY_SAVED_USER_TYPE);
        editor.apply();
    }

    private void loadSavedCredentials() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean rememberMe = prefs.getBoolean(KEY_REMEMBER_ME, false);

        if (rememberMe) {
            String savedEmail = prefs.getString(KEY_SAVED_EMAIL, "");
            String savedPassword = prefs.getString(KEY_SAVED_PASSWORD, "");
            String savedUserType = prefs.getString(KEY_SAVED_USER_TYPE, "student");

            if (!savedEmail.isEmpty() && !savedPassword.isEmpty()) {
                emailInput.setText(savedEmail);
                passwordInput.setText(savedPassword);
                rememberMeCheckbox.setChecked(true);

                // Set spinner to saved user type
                ArrayAdapter adapter = (ArrayAdapter) userTypeSpinner.getAdapter();
                int position = adapter.getPosition(savedUserType.substring(0, 1).toUpperCase() + savedUserType.substring(1));
                if (position >= 0) {
                    userTypeSpinner.setSelection(position);
                }
            }
        }
    }

    private void checkAutoLogin() {
        // Only check auto-login if user is authenticated
        if (mAuth == null) {
            mAuth = FirebaseAuth.getInstance();
        }

        // Don't read Firebase data if user is not logged in
        if (mAuth.getCurrentUser() == null) {
            return;
        }

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean rememberMe = prefs.getBoolean(KEY_REMEMBER_ME, false);

        if (rememberMe) {
            // User is already logged in, verify user type and redirect
            String userId = mAuth.getCurrentUser().getUid();
            String savedUserType = prefs.getString(KEY_SAVED_USER_TYPE, "student");

            // Verify user type from database before auto-login
            databaseRef.child(userId).addListenerForSingleValueEvent(new ValueEventListener() {
                @Override
                public void onDataChange(DataSnapshot snapshot) {
                    if (snapshot.exists()) {
                        String dbUserType = snapshot.child("userType").getValue(String.class);
                        if (dbUserType != null && dbUserType.equals(savedUserType)) {
                            redirectToDashboard(savedUserType);
                        }
                    }
                }

                @Override
                public void onCancelled(DatabaseError error) {
                    // If error, just stay on login screen - don't show error to user
                }
            });
        }
    }

    private void redirectToDashboard(String userType) {
        if (userType.equals("student")) {
            startActivity(new Intent(LoginActivity.this, StudentDashboardActivity.class));
            finish();
        } else {
            startActivity(new Intent(LoginActivity.this, DepartmentSelectionActivity.class));
            finish();
        }
    }

    /**
     * Create new user at auth.uid immediately (fast login)
     */
    private void createNewUserAtAuthUid(String authUid, String email, String userRole) {
        HashMap<String, Object> userData = new HashMap<>();
        userData.put("email", email);
        userData.put("userType", userRole != null ? userRole : selectedUserType);
        userData.put("role", userRole != null ? userRole : selectedUserType);
        userData.put("fullName", email.split("@")[0]); // Default name from email
        userData.put("createdAt", com.google.firebase.database.ServerValue.TIMESTAMP);
        
        databaseRef.child(authUid).updateChildren(userData)
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        // User created, continue login immediately
                        proceedWithLogin(authUid, userRole);
                    } else {
                        Toast.makeText(LoginActivity.this, 
                                "Failed to create user profile. Please try again.", 
                                Toast.LENGTH_LONG).show();
                        loginBtn.showLoading(false);
                    }
                });
    }
    
    /**
     * Quick migration check in background (non-blocking, doesn't delay login)
     */
    private void quickMigrationCheck(String authUid, String email, String userRole) {
        // Only check most common old keys (limit to 3 for speed)
        String[] commonOldKeys = {"staff_ict", "admin001", "staff_library"};
        
        for (String oldKey : commonOldKeys) {
            databaseRef.child(oldKey).addListenerForSingleValueEvent(new ValueEventListener() {
                @Override
                public void onDataChange(DataSnapshot snapshot) {
                    if (snapshot.exists()) {
                        String oldEmail = snapshot.child("email").getValue(String.class);
                        if (email.equalsIgnoreCase(oldEmail != null ? oldEmail : "")) {
                            // Found match - migrate in background
                            Map<String, Object> userData = (Map<String, Object>) snapshot.getValue();
                            if (userData != null) {
                                userData.put("role", userRole != null ? userRole : userData.get("userType"));
                                userData.put("userType", userData.get("userType") != null ? userData.get("userType") : userRole);
                                userData.put("email", email);
                                
                                // Update user at auth.uid with migrated data
                                databaseRef.child(authUid).updateChildren(userData);
                                // Delete old key
                                databaseRef.child(oldKey).removeValue();
                            }
                        }
                    }
                }
                
                @Override
                public void onCancelled(DatabaseError error) {
                    // Ignore errors in background migration
                }
            });
        }
    }
    
}