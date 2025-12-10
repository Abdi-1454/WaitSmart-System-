// package declaration
package com.example.waitsmart;

import android.content.Intent;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.waitsmart.ui.LoadingButton;

public class AuthActivity extends AppCompatActivity {

    private EditText emailInput, passwordInput;
    private LoadingButton loginBtn;
    private TextView signupText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_auth);

        // Initialize UI elements
        emailInput = findViewById(R.id.emailInput);
        passwordInput = findViewById(R.id.passwordInput);
        loginBtn = findViewById(R.id.loginBtn);
        signupText = findViewById(R.id.signupText);

        // Login button (goes to LoginActivity)
        loginBtn.setOnClickListener(v -> {
            loginBtn.showLoading(true);
            String email = emailInput.getText().toString().trim();
            String password = passwordInput.getText().toString().trim();

            if (email.isEmpty() || password.isEmpty()) {
                Toast.makeText(this, "Fill all fields", Toast.LENGTH_SHORT).show();
                loginBtn.showLoading(false);
                return;
            }

            // Redirect to LoginActivity (Firebase login logic handled there)
            Intent intent = new Intent(AuthActivity.this, LoginActivity.class);
            intent.putExtra("EMAIL", email);
            intent.putExtra("PASSWORD", password);
            startActivity(intent);
            loginBtn.showLoading(false);
        });

        // Sign Up link → choose Student or Staff
        signupText.setOnClickListener(v -> showUserTypeDialog());
    }

    private void showUserTypeDialog() {
        String[] userTypes = {"Student", "Staff"};
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Select User Type")
                .setItems(userTypes, (dialog, which) -> {
                    String selectedType = userTypes[which];
                    Intent intent = new Intent(AuthActivity.this, SignupActivity.class);
                    intent.putExtra("USER_TYPE", selectedType);
                    startActivity(intent);
                })
                .setCancelable(true)
                .show();
    }
}
