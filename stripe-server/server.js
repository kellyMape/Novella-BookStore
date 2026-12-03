
require("dotenv").config();

const express = require("express");
const Stripe = require("stripe");

const { initializeApp, cert } = require("firebase-admin/app");
const { getDatabase } = require("firebase-admin/database");
const { getAuth } = require("firebase-admin/auth");

const serviceAccount = require("./serviceAccountKey.json");

const firebaseApp = initializeApp({
    credential: cert(serviceAccount),
    databaseURL: "https://novella-bookstore-default-rtdb.firebaseio.com"
});

const db = getDatabase(firebaseApp);

    // Test Firebase connection
    db.ref("books").limitToFirst(1).once("value")
        .then(() => {
            console.log("Firebase connection successful!");
        })
        .catch(error => {
            console.error("Firebase connection error:", error.message);
        });



const app = express();
const PORT = 3000;

app.use(express.json());

// Check Stripe configuration
if (!process.env.STRIPE_SECRET_KEY ||
    !process.env.STRIPE_SECRET_KEY.startsWith("sk_test_")) {

    console.error("Stripe test secret key is missing.");
    process.exit(1);
}

// Initialize Stripe
const stripe = new Stripe(process.env.STRIPE_SECRET_KEY);

// Check that the server is running
app.get("/", (req, res) => {
    res.json({
        message: "Novella Android Stripe Server is running",
        stripeConfigured: true
    });
});



// Create a Stripe payment for the Android cart
app.post("/create-payment-intent", async (req, res) => {

    try {
        // Verify the Firebase user
        const authorization = req.headers.authorization || "";

        if (!authorization.startsWith("Bearer ")) {
            return res.status(401).json({
                error: "Please log in first."
            });
        }

        const idToken = authorization.substring(7);

        const decodedToken = await getAuth(firebaseApp)
            .verifyIdToken(idToken);

        const userId = decodedToken.uid;

        // Load the customer's cart from Firebase
        const cartSnapshot = await db.ref("carts/" + userId).get();

        if (!cartSnapshot.exists()) {
            return res.status(400).json({
                error: "Your cart is empty."
            });
        }

        const cart = cartSnapshot.val();
        const orderItems = {};

        let totalCents = 0;

        // Calculate prices using Firebase, not Android
        for (const [bookId, cartItem] of Object.entries(cart)) {

            const bookSnapshot = await db.ref("books/" + bookId).get();

            if (!bookSnapshot.exists()) {
                return res.status(400).json({
                    error: "A book is no longer available."
                });
            }

            const book = bookSnapshot.val();

            const price = Number(book.price);
            const quantity = Number(cartItem?.quantity ?? 1);

            if (!Number.isFinite(price) || price <= 0 ||
                !Number.isInteger(quantity) ||
                quantity < 1 || quantity > 100) {

                return res.status(400).json({
                    error: "Invalid cart item."
                });
            }

            const priceCents = Math.round(price * 100);

            totalCents += priceCents * quantity;

            orderItems[bookId] = {
                title: book.title || "Untitled Book",
                price: priceCents / 100,
                coverUrl: book.coverUrl || "",
                quantity: quantity
            };
        }

        if (!Number.isSafeInteger(totalCents) ||
            totalCents < 50) {

            return res.status(400).json({
                error: "Invalid payment amount."
            });
        }

        // Create the Stripe PaymentIntent

       const paymentIntent = await stripe.paymentIntents.create({
          amount: totalCents,
          currency: "cad",
          metadata: {
              userId: userId,
              platform: "android"
          }
       });


        // Save a pending payment record for later verification
        await db.ref("pendingPayments/" + paymentIntent.id).set({
            userId: userId,
            userEmail: decodedToken.email || "",
            items: orderItems,
            total: totalCents / 100,
            date: Date.now(),
            status: "Pending",
            paymentIntentId: paymentIntent.id
        });

        // Send the client secret to Android
        res.json({
            clientSecret: paymentIntent.client_secret
        });

    } catch (error) {
        console.error("Payment setup error:", error.message);

        res.status(500).json({
            error: "Unable to create payment."
        });
    }
});

 // Verify payment status securely with Stripe
app.post("/verify-payment", async (req, res) => {
    try {
        const authorization = req.headers.authorization || "";

        if (!authorization.startsWith("Bearer ")) {
            return res.status(401).json({
                error: "Authentication required"
            });
        }

        const decodedToken = await getAuth(firebaseApp)
            .verifyIdToken(authorization.substring(7));

        const paymentIntentId = req.body.paymentIntentId;
        console.log("Payment ID received from Android:", paymentIntentId);

        if (typeof paymentIntentId !== "string" ||
            !paymentIntentId.startsWith("pi_")) {
            return res.status(400).json({
                error: "Invalid payment ID"
            });
        }

        const pendingSnapshot = await db.ref(
            "pendingPayments/" + paymentIntentId
        ).get();

        if (!pendingSnapshot.exists()) {
            return res.status(404).json({
                error: "Payment record not found"
            });
        }

        const pending = pendingSnapshot.val();

        if (pending.userId !== decodedToken.uid) {
            return res.status(403).json({
                error: "This payment belongs to another user"
            });
        }

        const paymentIntent = await stripe.paymentIntents.retrieve(
            paymentIntentId
        );

        const verified =
            paymentIntent.status === "succeeded" &&
            paymentIntent.metadata.userId === decodedToken.uid &&
            paymentIntent.currency === "cad" &&
            paymentIntent.amount === Math.round(pending.total * 100);


if (!verified) {
    return res.status(400).json({
        verified: false,
        status: paymentIntent.status
    });
}

// Save the verified order only once
const orderRef = db.ref("orders/" + paymentIntentId);

await orderRef.transaction(currentOrder => {
    if (currentOrder !== null) {
        return;
    }

    return {
        userId: pending.userId,
        userEmail: pending.userEmail,
        items: pending.items,
        total: pending.total,
        date: pending.date,
        status: "Paid",
        paymentIntentId: paymentIntentId
    };
});

// Mark the pending payment as completed
await pendingSnapshot.ref.child("status").set("Paid");

res.json({
    verified: true,
    status: paymentIntent.status,
    orderId: paymentIntentId
});


    } catch (error) {
        console.error("Payment verification error:", error.message);

        res.status(500).json({
            error: "Unable to verify payment"
        });
    }
});


app.listen(PORT, "127.0.0.1", () => {
    console.log("Novella Stripe server running on port " + PORT);
    console.log("Stripe test configuration loaded.");
});
