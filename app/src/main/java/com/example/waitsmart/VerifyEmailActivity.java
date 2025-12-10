package com.example.waitsmart;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.waitsmart.ui.LoadingButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public class VerifyEmailActivity extends AppCompatActivity {

    private LoadingButton resendButton;
    private LoadingButton checkButton;
    private TextView infoText;
    private FirebaseAuth mAuth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_verify_email);

        mAuth = FirebaseAuth.getInstance();
        infoText = findViewById(R.id.verifyInfoText);
        resendButton = findViewById(R.id.btnResendEmail);
        checkButton = findViewById(R.id.btnCheckVerification);

        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser != null && currentUser.getEmail() != null) {
            infoText.setText(getString(R.string.verify_email_message, currentUser.getEmail()));
        } else {
            infoText.setText(getString(R.string.verify_email_generic_message));
        }

        resendButton.setOnClickListener(v -> {
            resendButton.showLoading(true);
            FirebaseUser user = mAuth.getCurrentUser();
            if (user != null) {
                user.sendEmailVerification().addOnCompleteListener(task -> {
                    resendButton.showLoading(false);
                    if (task.isSuccessful()) {
                        Toast.makeText(this, "Verification email re-sent.", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "Failed to resend email. Please try again.", Toast.LENGTH_SHORT).show();
                    }
                });
            } else {
                resendButton.showLoading(false);
                Toast.makeText(this, "Session expired. Please login again.", Toast.LENGTH_SHORT).show();
                redirectToLogin();
            }
        });

        checkButton.setOnClickListener(v -> {
            checkButton.showLoading(true);
            FirebaseUser user = mAuth.getCurrentUser();
            if (user == null) {
                checkButton.showLoading(false);
                Toast.makeText(this, "Session expired. Please login again.", Toast.LENGTH_SHORT).show();
                redirectToLogin();
                return;
            }

            user.reload().addOnCompleteListener(task -> {
                checkButton.showLoading(false);
                if (!task.isSuccessful()) {
                    Toast.makeText(this, "Unable to check verification. Try again.", Toast.LENGTH_SHORT).show();
                    return;
                }

                if (user.isEmailVerified()) {
                    Toast.makeText(this, "Email Verified! Proceed to login.", Toast.LENGTH_SHORT).show();
                    FirebaseAuth.getInstance().signOut();
                    redirectToLogin();
                } else {
                    Toast.makeText(this, "Email not verified yet.", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void redirectToLogin() {
        startActivity(new Intent(this, LoginActivity.class));
        finish();
    }
}

