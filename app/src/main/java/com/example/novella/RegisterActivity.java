package com.example.novella;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Patterns;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.DatabaseReference;
import java.util.HashMap;
import java.util.Map;
import com.google.firebase.auth.FirebaseUser;



public class RegisterActivity extends AppCompatActivity {

    EditText nameEditText, emailEditText, passwordEditText, confirmPassEditText;
    Button registerbtn, logInRegbtn;

    FirebaseAuth firebaseAuth;
    DatabaseReference db;


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_register);

        nameEditText = findViewById(R.id.nameregister);
        emailEditText = findViewById(R.id.emailregister);
        passwordEditText = findViewById(R.id.passwordregister);
        confirmPassEditText = findViewById(R.id.confirmpasswordregister);

        registerbtn = findViewById(R.id.registerbtn);
        logInRegbtn = findViewById(R.id.loginregbtn);

        firebaseAuth = FirebaseAuth.getInstance();
        db = FirebaseDatabase.getInstance().getReference("users");

        // Go to Login
        logInRegbtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                Intent intent = new Intent(RegisterActivity.this, LoginActivity.class);
                startActivity(intent);
                finish();
            }
        });

        // Register a new user
        registerbtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                registerUser();
            }
        });
    }


    private void registerUser() {

        // Get user information
        String name = nameEditText.getText().toString().trim();
        String email = emailEditText.getText().toString().trim();
        String password = passwordEditText.getText().toString();
        String confirmPassword = confirmPassEditText.getText().toString();

        // Check empty fields
        if (TextUtils.isEmpty(name) || TextUtils.isEmpty(email)
                || TextUtils.isEmpty(password)
                || TextUtils.isEmpty(confirmPassword)) {
            Toast.makeText(this, "Please fill all the fields", Toast.LENGTH_SHORT).show();
            return;
        }

        // Validate email
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            emailEditText.setError("Not Valid Email");
            emailEditText.requestFocus();
            return;
        }

        // Validate password
        if (password.length() < 6) {
            passwordEditText.setError("Password needs to be at least 6 characters");
            passwordEditText.requestFocus();
            return;
        }

        // Confirm password
        if (!password.equals(confirmPassword)) {
            confirmPassEditText.setError("Passwords do not match");
            confirmPassEditText.requestFocus();
            return;
        }

        registerbtn.setEnabled(false);

        // Create account in Firebase Authentication
        firebaseAuth.createUserWithEmailAndPassword(email, password)
                .addOnCompleteListener(task -> {

                    if (task.isSuccessful()) {

                        FirebaseUser user = firebaseAuth.getCurrentUser();

                        if (user != null) {
                            // Save user information in Realtime Database
                            Map<String, Object> userData = new HashMap<>();
                            userData.put("name", name);
                            userData.put("email", email);
                            userData.put("role", "customer");

                            db.child(user.getUid())
                                    .setValue(userData)
                                    .addOnSuccessListener(aVoid -> {

                                        Toast.makeText(RegisterActivity.this,
                                                "Account created successfully",
                                                Toast.LENGTH_SHORT).show();

                                        // Open MainActivity
                                        startActivity(new Intent(
                                                RegisterActivity.this,
                                                MainActivity.class));
                                        finish();
                                    })
                                    .addOnFailureListener(e -> {

                                        Toast.makeText(RegisterActivity.this,
                                                "Error saving user: " + e.getMessage(),
                                                Toast.LENGTH_LONG).show();

                                        registerbtn.setEnabled(true);
                                    });

                        } else {
                            Toast.makeText(RegisterActivity.this,
                                    "User not found",
                                    Toast.LENGTH_SHORT).show();

                            registerbtn.setEnabled(true);
                        }

                    } else {
                        Toast.makeText(RegisterActivity.this,
                                "Register failed: " + task.getException().getMessage(),
                                Toast.LENGTH_LONG).show();

                        registerbtn.setEnabled(true);
                    }
                });
    }


    @Override
    protected void onStart() {
        super.onStart();

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser != null) {
            Intent intent = new Intent(RegisterActivity.this, MainActivity.class);
            startActivity(intent);
            finish();
        }
    }
}
