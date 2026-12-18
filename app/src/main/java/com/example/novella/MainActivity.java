package com.example.novella;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import android.widget.ListView;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;


public class MainActivity extends AppCompatActivity {

    TextView email, showName, pageTitle, temporarySection;

    View homeSection, profileSection, fragmentContainer;

    Button btnHome, btnCatalog, btnWishlist;
    Button btnCart, btnProfile;
    Button signout, deleteAccount;

    FirebaseAuth firebaseAuth;
    private ListView listViewHomeRecommended;
    private ArrayList<Book> recommendedBooks;
    private BookAdapter bookAdapter;
    private DatabaseReference booksReference;
    private ValueEventListener recommendedListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        email = findViewById(R.id.showEmail);
        showName = findViewById(R.id.showName);
        pageTitle = findViewById(R.id.pageTitle);

        homeSection = findViewById(R.id.homeSection);
        profileSection = findViewById(R.id.profileSection);
        fragmentContainer = findViewById(R.id.fragmentContainer);
        temporarySection = findViewById(R.id.temporarySection);

        btnHome = findViewById(R.id.btnHome);
        btnCatalog = findViewById(R.id.btnCatalog);
        btnWishlist = findViewById(R.id.btnWishlist);
        btnCart = findViewById(R.id.btnCart);
        btnProfile = findViewById(R.id.btnProfile);


        signout = findViewById(R.id.signout);
        deleteAccount = findViewById(R.id.delete);

        firebaseAuth = FirebaseAuth.getInstance();

        FirebaseUser currentUser = firebaseAuth.getCurrentUser();

        if (currentUser == null) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        email.setText(currentUser.getEmail());

        // Recommended books on Home
        listViewHomeRecommended = findViewById(
                R.id.listViewHomeRecommended);

        recommendedBooks = new ArrayList<>();

        bookAdapter = new BookAdapter(
                this, recommendedBooks);

        listViewHomeRecommended.setAdapter(bookAdapter);

        // Open selected book details
        listViewHomeRecommended.setOnItemClickListener(
                (parent, view, position, id) -> {

                    Book book = recommendedBooks.get(position);

                    Intent intent = new Intent(
                            MainActivity.this,
                            BookDetailsActivity.class);

                    intent.putExtra("bookId", book.getId());
                    intent.putExtra("title", book.getTitle());
                    intent.putExtra("author", book.getAuthor());
                    intent.putExtra("genre", book.getGenre());
                    intent.putExtra("description", book.getDescription());
                    intent.putExtra("price", book.getPrice());
                    intent.putExtra("coverUrl", book.getCoverUrl());

                    startActivity(intent);
                });

          // Connect to Firebase
        booksReference = FirebaseDatabase.getInstance()
                .getReference("books");

        loadRecommendedBooks();

        // Home
        btnHome.setOnClickListener(v -> showHome());

        // Book Catalog
        btnCatalog.setOnClickListener(v -> showCatalog());

        // Open saved books
        btnWishlist.setOnClickListener(v ->
                startActivity(new Intent(
                        MainActivity.this,
                        WishlistActivity.class)));


        // Open Shopping Cart
        btnCart.setOnClickListener(v ->
                startActivity(new Intent(
                        MainActivity.this,
                        CartActivity.class)));


        // Profile
        btnProfile.setOnClickListener(v -> showProfile());

        findViewById(R.id.btnLibrary).setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, MyLibraryActivity.class)));

        findViewById(R.id.btnPurchaseHistory).setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, PurchaseHistoryActivity.class)));
        // Open Edit Profile screen
        findViewById(R.id.btnEditProfile).setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, EditProfileActivity.class)));



        // Sign out
        signout.setOnClickListener(v -> {

            firebaseAuth.signOut();

            startActivity(new Intent(
                    MainActivity.this, LoginActivity.class));

            finish();
        });


        // Delete account
        deleteAccount.setOnClickListener(v -> {

            new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Delete Account")
                    .setMessage("Are you sure?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete", (dialog, which) -> {

                        FirebaseUser user = firebaseAuth.getCurrentUser();

                        if (user == null) {
                            showMessage("User not found");
                            return;
                        }

                        DatabaseReference db = FirebaseDatabase.getInstance()
                                .getReference("users");

                        // Delete user from Realtime Database
                        db.child(user.getUid())
                                .removeValue()
                                .addOnSuccessListener(aVoid -> {

                                    // Delete user from Authentication
                                    user.delete()
                                            .addOnCompleteListener(task -> {

                                                if (task.isSuccessful()) {

                                                    showMessage("Account deleted successfully");

                                                    startActivity(new Intent(
                                                            MainActivity.this,
                                                            RegisterActivity.class));
                                                    finish();

                                                } else {
                                                    showMessage("Authentication deletion failed. Please sign in again.");
                                                }
                                            });
                                })
                                .addOnFailureListener(e -> {

                                    showMessage("Unable to delete user: " + e.getMessage());
                                });
                    })
                    .show();
        });


        String screen = savedInstanceState == null
                ? "Home"
                : savedInstanceState.getString("screen", "Home");

        switch (screen) {
            case "Book Catalog":
                showCatalog();
                break;
            case "My Profile":
                showProfile();
                break;
            case "My Wishlist":
                showTemporary("My Wishlist", "No saved books yet.");
                break;
            case "Shopping Cart":
                showTemporary("Shopping Cart", "Your cart is empty.");
                break;
            default:
                showHome();
        }
    }

    private void hideSections() {

        homeSection.setVisibility(View.GONE);
        profileSection.setVisibility(View.GONE);
        fragmentContainer.setVisibility(View.GONE);
        temporarySection.setVisibility(View.GONE);
    }

    private void showHome() {

        hideSections();

        pageTitle.setText("Novella");
        homeSection.setVisibility(View.VISIBLE);
    }

    // Load recommended books from Firebase
    private void loadRecommendedBooks() {

        recommendedListener = new ValueEventListener() {

            @Override
            public void onDataChange(DataSnapshot snapshot) {

                recommendedBooks.clear();

                for (DataSnapshot bookSnapshot
                        : snapshot.getChildren()) {

                    Book book = bookSnapshot.getValue(Book.class);

                    if (book != null) {

                        book.setId(bookSnapshot.getKey());

                        // Only recommended and available books
                        if (book.isRecommended()
                                && book.getIsAvailable()) {

                            recommendedBooks.add(book);
                        }
                    }
                }

                bookAdapter.notifyDataSetChanged();
            }

            @Override
            public void onCancelled(DatabaseError error) {

                showMessage("Error: " + error.getMessage());
            }
        };

        booksReference.addValueEventListener(recommendedListener);
    }

    private void showCatalog() {

        hideSections();

        pageTitle.setText("Book Catalog");

        fragmentContainer.setVisibility(View.VISIBLE);

        if (getSupportFragmentManager()
                .findFragmentById(R.id.fragmentContainer) == null) {

            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.fragmentContainer,
                            new CatalogFragment())
                    .commitNow();
        }
    }

    private void showProfile() {

        hideSections();

        pageTitle.setText("My Profile");
        profileSection.setVisibility(View.VISIBLE);
    }

    private void showTemporary(String title, String message) {

        hideSections();

        pageTitle.setText(title);

        temporarySection.setText(message);
        temporarySection.setVisibility(View.VISIBLE);
    }

    private void showMessage(String message) {

        Toast.makeText(this, message,
                Toast.LENGTH_SHORT).show();
    }


    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putString("screen",
                pageTitle.getText().toString());
        super.onSaveInstanceState(outState);
    }


    @Override
    protected void onResume() {
        super.onResume();

        FirebaseUser user = firebaseAuth.getCurrentUser();

        if (user != null) {

            DatabaseReference db = FirebaseDatabase.getInstance()
                    .getReference("users");

            db.child(user.getUid())
                    .get()
                    .addOnSuccessListener(snapshot -> {

                        if (snapshot.exists()) {

                            String name = snapshot.child("name")
                                    .getValue(String.class);

                            String userEmail = snapshot.child("email")
                                    .getValue(String.class);

                            showName.setText(name == null || name.isEmpty()
                                    ? "Customer" : name);

                            email.setText(userEmail == null
                                    ? user.getEmail() : userEmail);
                        }
                    })
                    .addOnFailureListener(e -> {
                        Toast.makeText(this,
                                "Unable to load profile",
                                Toast.LENGTH_SHORT).show();
                    });
        }
    }
    @Override
    protected void onDestroy() {

        if (booksReference != null
                && recommendedListener != null) {

            booksReference.removeEventListener(
                    recommendedListener);
        }

        super.onDestroy();
    }

}