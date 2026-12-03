package com.example.novella;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Button;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.Locale;

import com.stripe.android.PaymentConfiguration;
import com.stripe.android.paymentsheet.PaymentSheet;
import com.stripe.android.paymentsheet.PaymentSheetResult;
import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.JsonObjectRequest;
import com.android.volley.toolbox.Volley;

import org.json.JSONObject;


public class CartActivity extends AppCompatActivity {

    private ListView listViewCart;
    private TextView textViewEmptyCart, textViewCartTotal;
    private Button btnCheckout;

    private ArrayList<Book> cartBooks;
    private BookAdapter bookAdapter;

    private DatabaseReference cartRef;
    private DatabaseReference booksRef;

    // Stripe PaymentSheet
    private PaymentSheet paymentSheet;

    // Current Stripe payment ID
    private String currentPaymentIntentId;

    // Stripe publishable key
    private static final String PUBLISHABLE_KEY = "pk_test_51UflemFTzD4jri8EI7KPbV0N93mMQh9rCAPkbnfjujXIrru7BemYrmiJs8sSZaP0N7UzZTLjY0A8RMwd2yrQsagQ00i1vqTOXU";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_cart);
        // Initialize Stripe
        PaymentConfiguration.init(this, PUBLISHABLE_KEY);
        // Initialize Stripe PaymentSheet
        paymentSheet = new PaymentSheet(this, this::onPaymentResult);

        // Connect views
        listViewCart = findViewById(R.id.listViewCart);
        textViewEmptyCart = findViewById(R.id.textViewEmptyCart);
        textViewCartTotal = findViewById(R.id.textViewCartTotal);
        btnCheckout = findViewById(R.id.btnCheckout);

        // Back to the previous screen
        findViewById(R.id.btnBackCart)
                .setOnClickListener(v -> finish());

        // Get current user
        FirebaseUser user = FirebaseAuth.getInstance()
                .getCurrentUser();

        if (user == null) {
            Toast.makeText(this, "Please log in first",
                    Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // Create book list and adapter
        cartBooks = new ArrayList<>();
        bookAdapter = new BookAdapter(this, cartBooks);
        listViewCart.setAdapter(bookAdapter);

        // Connect to Firebase
        FirebaseDatabase database = FirebaseDatabase.getInstance();

        cartRef = database.getReference("carts")
                .child(user.getUid());

        booksRef = database.getReference("books");

        // Open book details when selected
        listViewCart.setOnItemClickListener(
                (parent, view, position, id) -> {

                    Book book = cartBooks.get(position);

                    Intent intent = new Intent(
                            CartActivity.this,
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

        // Long press a book to remove it
        listViewCart.setOnItemLongClickListener(
                (parent, view, position, id) -> {

                    Book book = cartBooks.get(position);

                    new AlertDialog.Builder(CartActivity.this)
                            .setTitle("Remove Book")
                            .setMessage("Remove " + book.getTitle()
                                    + " from your cart?")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Remove", (dialog, which) ->
                                    removeBook(book.getId()))
                            .show();

                    return true;
                });

        // Open Stripe Checkout
        btnCheckout.setOnClickListener(v -> createPaymentIntent());

        btnCheckout.setEnabled(false);

        // Load books from Firebase
        loadCart();

    }

    // Load books saved in the user's cart
    private void loadCart() {

        cartRef.addValueEventListener(new ValueEventListener() {

            @Override
            public void onDataChange(@NonNull DataSnapshot cartSnapshot) {
                android.util.Log.d("NOVELLA_CART",
                        "Current UID: " + FirebaseAuth.getInstance().getUid());

                android.util.Log.d("NOVELLA_CART",
                        "Cart items: " + cartSnapshot.getChildrenCount());

                booksRef.get().addOnSuccessListener(booksSnapshot -> {

                    cartBooks.clear();
                    double total = 0;

                    // Match cart IDs with books in Firebase
                    for (DataSnapshot cartItem : cartSnapshot.getChildren()) {

                        String bookId = cartItem.getKey();

                        if (bookId == null) {
                            continue;
                        }

                        Book book = booksSnapshot.child(bookId)
                                .getValue(Book.class);

                        android.util.Log.d("NOVELLA_CART",
                                "Book ID: " + bookId + " | Found: " + (book != null));

                        if (book != null) {
                            book.setId(bookId);
                            cartBooks.add(book);
                            total += book.getPrice();
                        }
                    }

                    // Update the book list
                    bookAdapter.notifyDataSetChanged();

                    // Show empty message if needed
                    textViewEmptyCart.setVisibility(
                            cartBooks.isEmpty() ? View.VISIBLE : View.GONE);

                    // Display the total
                    textViewCartTotal.setText(String.format(
                            Locale.US, "Total: $ %.2f", total));

                    // Enable checkout only with books
                    btnCheckout.setEnabled(!cartBooks.isEmpty());

                }).addOnFailureListener(e ->
                        Toast.makeText(CartActivity.this,
                                "Error loading books: " + e.getMessage(),
                                Toast.LENGTH_LONG).show());
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {

                Toast.makeText(CartActivity.this,
                        "Error loading cart: " + error.getMessage(),
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    // Remove selected book from Firebase cart
    private void removeBook(String bookId) {

        if (bookId == null) {
            return;
        }

        cartRef.child(bookId).removeValue()
                .addOnSuccessListener(unused ->
                        Toast.makeText(this,
                                "Book removed from cart",
                                Toast.LENGTH_SHORT).show())
                .addOnFailureListener(e ->
                        Toast.makeText(this,
                                "Error: " + e.getMessage(),
                                Toast.LENGTH_LONG).show());
    }


    // Handle Stripe payment result
    private void onPaymentResult(PaymentSheetResult result) {

        if (result instanceof PaymentSheetResult.Completed) {

            // Verify payment with our server
            verifyPayment();

        } else if (result instanceof PaymentSheetResult.Canceled) {

            Toast.makeText(this,
                    "Payment canceled",
                    Toast.LENGTH_SHORT).show();

        } else if (result instanceof PaymentSheetResult.Failed) {

            Toast.makeText(this,
                    "Payment failed. Please try again.",
                    Toast.LENGTH_LONG).show();
        }
    }

    // Request a Stripe payment from our server
    private void createPaymentIntent() {

        FirebaseUser user = FirebaseAuth.getInstance()
                .getCurrentUser();

        if (user == null) {
            Toast.makeText(this, "Please log in first",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        // Get the Firebase authentication token
        user.getIdToken(false).addOnSuccessListener(tokenResult -> {

            String idToken = tokenResult.getToken();

            if (idToken == null) {
                Toast.makeText(this, "Unable to authenticate",
                        Toast.LENGTH_SHORT).show();
                return;
            }

            String url = "http://127.0.0.1:3000/create-payment-intent";

            // Send request to the backend
            JsonObjectRequest request = new JsonObjectRequest(
                    Request.Method.POST,
                    url,
                    new JSONObject(),

                    response -> {
                        try {
                            String clientSecret =
                                    response.getString("clientSecret");

                            // Save the PaymentIntent ID for verification
                            currentPaymentIntentId = clientSecret.split("_secret_")[0];

                            // Open Stripe PaymentSheet
                            paymentSheet.presentWithPaymentIntent(
                                    clientSecret,
                                    new PaymentSheet.Configuration(
                                            "Novella Bookstore"
                                    )
                            );

                        } catch (Exception e) {
                            Toast.makeText(this,
                                    "Payment setup error",
                                    Toast.LENGTH_LONG).show();
                        }
                    },

                    error -> {
                        Toast.makeText(this,
                                "Unable to start checkout: "
                                        + error.toString(),
                                Toast.LENGTH_LONG).show();
                    }
            ) {
                @Override
                public java.util.Map<String, String> getHeaders() {

                    java.util.Map<String, String> headers =
                            new java.util.HashMap<>();

                    headers.put("Authorization", "Bearer " + idToken);
                    headers.put("Content-Type", "application/json");

                    return headers;
                }
            };

            RequestQueue queue = Volley.newRequestQueue(this);
            queue.add(request);

        }).addOnFailureListener(e -> {
            Toast.makeText(this,
                    "Authentication error: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        });
    }

    // Verify completed payment with Stripe server
    private void verifyPayment() {

        if (currentPaymentIntentId == null) {
            Toast.makeText(this,
                    "Payment ID not found",
                    Toast.LENGTH_LONG).show();
            return;
        }

        FirebaseUser user = FirebaseAuth.getInstance()
                .getCurrentUser();

        if (user == null) {
            Toast.makeText(this,
                    "Please log in again",
                    Toast.LENGTH_LONG).show();
            return;
        }

        btnCheckout.setEnabled(false);

        user.getIdToken(false).addOnSuccessListener(tokenResult -> {

            try {
                JSONObject json = new JSONObject();
                json.put("paymentIntentId", currentPaymentIntentId);

                String url = "http://127.0.0.1:3000/verify-payment";

                JsonObjectRequest request = new JsonObjectRequest(
                        Request.Method.POST,
                        url,
                        json,

                        response -> {
                            if (response.optBoolean("verified", false)) {

                                Toast.makeText(this,
                                        "Payment confirmed!",
                                        Toast.LENGTH_LONG).show();

                                // Order has been saved by the server.
                                // Clear the customer's cart.
                                cartRef.removeValue()
                                        .addOnSuccessListener(unused -> {
                                            Toast.makeText(this,
                                                    "Purchase completed!",
                                                    Toast.LENGTH_LONG).show();
                                        })
                                        .addOnFailureListener(e -> {
                                            Toast.makeText(this,
                                                    "Payment saved, but cart could not be cleared",
                                                    Toast.LENGTH_LONG).show();
                                        });

                            } else {
                                btnCheckout.setEnabled(true);
                                Toast.makeText(this,
                                        "Payment not verified",
                                        Toast.LENGTH_LONG).show();
                            }
                        },

                        error -> {
                            btnCheckout.setEnabled(true);
                            android.util.Log.e("NOVELLA_PAYMENT",
                                    "Verification failed. HTTP status: " +
                                            (error.networkResponse != null
                                                    ? error.networkResponse.statusCode
                                                    : "No response"), error);
                            if (error.networkResponse != null &&
                                    error.networkResponse.data != null) {

                                android.util.Log.e("NOVELLA_PAYMENT",
                                        "Server response: " +
                                                new String(error.networkResponse.data,
                                                        java.nio.charset.StandardCharsets.UTF_8));
                            }
                            Toast.makeText(this,
                                    "Verification unavailable. Check your purchase before paying again.",
                                    Toast.LENGTH_LONG).show();
                        }
                ) {
                    @Override
                    public java.util.Map<String, String> getHeaders() {

                        java.util.Map<String, String> headers =
                                new java.util.HashMap<>();

                        headers.put("Authorization",
                                "Bearer " + tokenResult.getToken());

                        return headers;
                    }
                };

                Volley.newRequestQueue(this).add(request);

            } catch (Exception e) {
                btnCheckout.setEnabled(true);
                Toast.makeText(this,
                        "Payment verification error",
                        Toast.LENGTH_LONG).show();
            }

        }).addOnFailureListener(e -> {
            btnCheckout.setEnabled(true);
            Toast.makeText(this,
                    "Authentication error",
                    Toast.LENGTH_LONG).show();
        });
    }


}
