
import java.sql.*;
import java.util.Scanner;
import java.math.BigDecimal;
import java.math.RoundingMode;

public class RetailBillingSystem {

    static Scanner sc = new Scanner(System.in);

    static long currentBillId = 0;

    static final BigDecimal ZERO = BigDecimal.ZERO;

    public static void main(String[] args) {

        // Resume an existing open bill if available
        try (Connection con = DBConnection.getConnection()) {

            String sql =
                "SELECT bill_id FROM bills " +
                "WHERE status = 'OPEN' " +
                "ORDER BY bill_id DESC LIMIT 1";

            try (PreparedStatement ps =
                    con.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {

                if (rs.next()) {
                    currentBillId = rs.getLong("bill_id");
                    System.out.println(
                        "Resumed Bill Number: " + currentBillId
                    );
                }
            }

        } catch (SQLException e) {
            System.out.println("Database Error: " + e.getMessage());
            return;
        }

        int choice;

        do {
            System.out.println("\n===== RETAIL BILLING SYSTEM =====");
            System.out.println("1. Display Products");
            System.out.println("2. Create New Bill");
            System.out.println("3. Add Product to Bill");
            System.out.println("4. View Current Bill");
            System.out.println("5. Apply Discount");
            System.out.println("6. Make Payment");
            System.out.println("7. View Completed Bills");
            System.out.println("8. Exit");

            System.out.print("Enter your choice: ");

            choice = sc.nextInt();

            switch (choice) {

                case 1:
                    displayProducts();
                    break;

                case 2:
                    createBill();
                    break;

                case 3:
                    addProduct();
                    break;

                case 4:
                    viewCurrentBill();
                    break;

                case 5:
                    applyDiscount();
                    break;

                case 6:
                    makePayment();
                    break;

                case 7:
                    viewCompletedBills();
                    break;

                case 8:
                    System.out.println("Thank you for shopping!");
                    break;

                default:
                    System.out.println("Invalid choice!");
            }

        } while (choice != 8);

        sc.close();
    }

    // =====================================
    // 1. DISPLAY PRODUCTS
    // =====================================

    static void displayProducts() {

        String sql = "SELECT * FROM products ORDER BY product_id";

        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            System.out.println("\n--------- PRODUCT INVENTORY ---------");

            System.out.printf(
                "%-10s %-15s %-12s %-10s%n",
                "ID", "Product", "Price", "Stock"
            );

            while (rs.next()) {

                System.out.printf(
                    "%-10d %-15s %-12.2f %-10d%n",
                    rs.getInt("product_id"),
                    rs.getString("product_name"),
                    rs.getBigDecimal("price"),
                    rs.getInt("stock")
                );
            }

        } catch (SQLException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    // =====================================
    // 2. CREATE NEW BILL
    // =====================================

    static void createBill() {

        if (currentBillId != 0) {
            System.out.println(
                "Complete the current bill before creating another!"
            );
            return;
        }

        String sql =
            "INSERT INTO bills " +
            "(subtotal, discount_percent, discount_amount, final_amount) " +
            "VALUES (0, 0, 0, 0)";

        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(
                 sql, Statement.RETURN_GENERATED_KEYS
             )) {

            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {

                if (rs.next()) {

                    currentBillId = rs.getLong(1);

                    System.out.println(
                        "\nNew Bill Created Successfully!"
                    );

                    System.out.println(
                        "Bill Number: " + currentBillId
                    );
                }
            }

        } catch (SQLException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    // =====================================
    // 3. ADD PRODUCT TO BILL
    // =====================================

    static void addProduct() {

        if (currentBillId == 0) {
            System.out.println("Please create a bill first!");
            return;
        }

        displayProducts();

        System.out.print("\nEnter Product ID: ");
        int id = sc.nextInt();

        System.out.print("Enter Quantity: ");
        int quantity = sc.nextInt();

        if (quantity <= 0) {
            System.out.println("Invalid quantity!");
            return;
        }

        Connection con = null;

        try {

            con = DBConnection.getConnection();
            con.setAutoCommit(false);

            // Check that bill is still open
            String billSql =
                "SELECT status FROM bills " +
                "WHERE bill_id = ? FOR UPDATE";

            try (PreparedStatement ps =
                    con.prepareStatement(billSql)) {

                ps.setLong(1, currentBillId);

                try (ResultSet rs = ps.executeQuery()) {

                    if (!rs.next() ||
                        !rs.getString("status").equals("OPEN")) {

                        throw new SQLException("Bill is not open!");
                    }
                }
            }

            // Lock product record
            String productSql =
                "SELECT product_name, price, stock " +
                "FROM products WHERE product_id = ? FOR UPDATE";

            BigDecimal price;
            String name;
            int stock;

            try (PreparedStatement ps =
                    con.prepareStatement(productSql)) {

                ps.setInt(1, id);

                try (ResultSet rs = ps.executeQuery()) {

                    if (!rs.next()) {
                        throw new SQLException("Product not found!");
                    }

                    name = rs.getString("product_name");
                    price = rs.getBigDecimal("price");
                    stock = rs.getInt("stock");
                }
            }

            // Check existing cart quantity
            String checkSql =
                "SELECT quantity FROM bill_items " +
                "WHERE bill_id = ? AND product_id = ?";

            int oldQuantity = 0;

            try (PreparedStatement ps =
                    con.prepareStatement(checkSql)) {

                ps.setLong(1, currentBillId);
                ps.setInt(2, id);

                try (ResultSet rs = ps.executeQuery()) {

                    if (rs.next()) {
                        oldQuantity = rs.getInt("quantity");
                    }
                }
            }

            if (oldQuantity + quantity > stock) {
                throw new SQLException("Insufficient stock!");
            }

            int newQuantity = oldQuantity + quantity;

            BigDecimal amount = price.multiply(
                BigDecimal.valueOf(newQuantity)
            );

            // Insert or update cart item
            String itemSql =
                "INSERT INTO bill_items " +
                "(bill_id, product_id, quantity, price, amount) " +
                "VALUES (?, ?, ?, ?, ?) " +
                "ON DUPLICATE KEY UPDATE " +
                "quantity = VALUES(quantity), " +
                "price = VALUES(price), " +
                "amount = VALUES(amount)";

            try (PreparedStatement ps =
                    con.prepareStatement(itemSql)) {

                ps.setLong(1, currentBillId);
                ps.setInt(2, id);
                ps.setInt(3, newQuantity);
                ps.setBigDecimal(4, price);
                ps.setBigDecimal(5, amount);

                ps.executeUpdate();
            }

            // Recalculate subtotal and final amount
            updateBillTotal(con);

            con.commit();

            System.out.println(
                name + " added successfully!"
            );

        } catch (Exception e) {

            rollback(con);

            System.out.println("Error: " + e.getMessage());

        } finally {
            closeConnection(con);
        }
    }

    // =====================================
    // 4. UPDATE BILL TOTAL
    // =====================================

    static void updateBillTotal(Connection con)
            throws SQLException {

        String sql =
            "UPDATE bills SET " +
            "subtotal = (" +
            "SELECT COALESCE(SUM(amount), 0) " +
            "FROM bill_items WHERE bill_id = ?" +
            "), " +
            "discount_amount = (" +
            "subtotal * discount_percent / 100" +
            "), " +
            "final_amount = (" +
            "subtotal - (subtotal * discount_percent / 100)" +
            ") " +
            "WHERE bill_id = ?";

        try (PreparedStatement ps =
                con.prepareStatement(sql)) {

            ps.setLong(1, currentBillId);
            ps.setLong(2, currentBillId);

            ps.executeUpdate();
        }
    }

    // =====================================
    // 5. VIEW CURRENT BILL
    // =====================================

    static void viewCurrentBill() {

        if (currentBillId == 0) {
            System.out.println("No active bill!");
            return;
        }

        String itemSql =
            "SELECT p.product_name, bi.price, " +
            "bi.quantity, bi.amount " +
            "FROM bill_items bi " +
            "JOIN products p ON bi.product_id = p.product_id " +
            "WHERE bi.bill_id = ?";

        try (Connection con = DBConnection.getConnection()) {

            try (PreparedStatement ps =
                    con.prepareStatement(itemSql)) {

                ps.setLong(1, currentBillId);

                try (ResultSet rs = ps.executeQuery()) {

                    System.out.println("\n========== CURRENT BILL ==========");
                    System.out.println("Bill Number: " + currentBillId);

                    System.out.printf(
                        "%-15s %-10s %-10s %-10s%n",
                        "Product", "Price", "Quantity", "Amount"
                    );

                    boolean found = false;

                    while (rs.next()) {

                        found = true;

                        System.out.printf(
                            "%-15s %-10.2f %-10d %-10.2f%n",
                            rs.getString("product_name"),
                            rs.getBigDecimal("price"),
                            rs.getInt("quantity"),
                            rs.getBigDecimal("amount")
                        );
                    }

                    if (!found) {
                        System.out.println("No products added yet!");
                        return;
                    }
                }
            }

            String billSql =
                "SELECT subtotal, discount_amount, final_amount " +
                "FROM bills WHERE bill_id = ?";

            try (PreparedStatement ps =
                    con.prepareStatement(billSql)) {

                ps.setLong(1, currentBillId);

                try (ResultSet rs = ps.executeQuery()) {

                    if (rs.next()) {

                        System.out.println("-----------------------------------");

                        System.out.println(
                            "Subtotal: " + rs.getBigDecimal("subtotal")
                        );

                        System.out.println(
                            "Discount: " +
                            rs.getBigDecimal("discount_amount")
                        );

                        System.out.println(
                            "Final Amount: " +
                            rs.getBigDecimal("final_amount")
                        );
                    }
                }
            }

        } catch (SQLException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    // =====================================
    // 6. APPLY DISCOUNT
    // =====================================

    static void applyDiscount() {

        if (currentBillId == 0) {
            System.out.println("Create a bill first!");
            return;
        }

        System.out.print("Enter discount percentage: ");
        BigDecimal percentage = sc.nextBigDecimal();

        if (percentage.compareTo(ZERO) < 0 ||
            percentage.compareTo(new BigDecimal("100")) > 0) {

            System.out.println("Invalid discount percentage!");
            return;
        }

        String sql =
            "UPDATE bills SET " +
            "discount_percent = ?, " +
            "discount_amount = subtotal * ? / 100, " +
            "final_amount = subtotal - (subtotal * ? / 100) " +
            "WHERE bill_id = ? AND status = 'OPEN' " +
            "AND EXISTS (" +
            "SELECT 1 FROM bill_items WHERE bill_id = ?" +
            ")";

        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setBigDecimal(1, percentage);
            ps.setBigDecimal(2, percentage);
            ps.setBigDecimal(3, percentage);
            ps.setLong(4, currentBillId);
            ps.setLong(5, currentBillId);

            int rows = ps.executeUpdate();

            if (rows == 0) {
                System.out.println(
                    "Add products before applying discount!"
                );
                return;
            }

            System.out.println("Discount applied successfully!");

            viewCurrentBill();

        } catch (SQLException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    // =====================================
    // 7. MAKE PAYMENT
    // =====================================

    static void makePayment() {

        if (currentBillId == 0) {
            System.out.println("No active bill!");
            return;
        }

        viewCurrentBill();

        Connection con = null;

        try {

            con = DBConnection.getConnection();
            con.setAutoCommit(false);

            // Lock the bill
            String billSql =
                "SELECT final_amount FROM bills " +
                "WHERE bill_id = ? AND status = 'OPEN' " +
                "FOR UPDATE";

            BigDecimal finalAmount;

            try (PreparedStatement ps =
                    con.prepareStatement(billSql)) {

                ps.setLong(1, currentBillId);

                try (ResultSet rs = ps.executeQuery()) {

                    if (!rs.next()) {
                        throw new SQLException("Invalid or closed bill!");
                    }

                    finalAmount = rs.getBigDecimal("final_amount");
                }
            }

            if (finalAmount.compareTo(ZERO) <= 0) {
                throw new SQLException("Bill amount must be greater than zero!");
            }

            System.out.println(
                "\nAmount to Pay: " + finalAmount
            );

            System.out.print("Enter Payment Amount: ");
            BigDecimal payment = sc.nextBigDecimal();

            if (payment.compareTo(ZERO) <= 0) {
                throw new SQLException("Invalid payment amount!");
            }

            if (payment.compareTo(finalAmount) < 0) {

                con.rollback();

                System.out.println("Insufficient payment!");

                System.out.println(
                    "Remaining Amount: " +
                    finalAmount.subtract(payment)
                );

                return;
            }

            // Lock and verify stock for every product
            String itemsSql =
                "SELECT product_id, quantity " +
                "FROM bill_items WHERE bill_id = ? " +
                "ORDER BY product_id FOR UPDATE";

            try (PreparedStatement ps =
                    con.prepareStatement(itemsSql)) {

                ps.setLong(1, currentBillId);

                try (ResultSet rs = ps.executeQuery()) {

                    while (rs.next()) {

                        int productId = rs.getInt("product_id");
                        int quantity = rs.getInt("quantity");

                        String stockSql =
                            "SELECT stock FROM products " +
                            "WHERE product_id = ? FOR UPDATE";

                        try (PreparedStatement stockPs =
                                con.prepareStatement(stockSql)) {

                            stockPs.setInt(1, productId);

                            try (ResultSet stockRs =
                                    stockPs.executeQuery()) {

                                if (!stockRs.next() ||
                                    stockRs.getInt("stock") < quantity) {

                                    throw new SQLException(
                                        "Insufficient stock for product ID: " +
                                        productId
                                    );
                                }
                            }
                        }
                    }
                }
            }

            // Update inventory
            String updateStock =
                "UPDATE products SET stock = stock - ? " +
                "WHERE product_id = ? AND stock >= ?";

            try (PreparedStatement ps =
                    con.prepareStatement(updateStock)) {

                try (PreparedStatement itemPs =
                        con.prepareStatement(itemsSql)) {

                    itemPs.setLong(1, currentBillId);

                    try (ResultSet rs = itemPs.executeQuery()) {

                        while (rs.next()) {

                            int productId = rs.getInt("product_id");
                            int quantity = rs.getInt("quantity");

                            ps.setInt(1, quantity);
                            ps.setInt(2, productId);
                            ps.setInt(3, quantity);

                            if (ps.executeUpdate() != 1) {
                                throw new SQLException(
                                    "Stock update failed!"
                                );
                            }
                        }
                    }
                }
            }

            BigDecimal change = payment.subtract(finalAmount);

            // Insert payment record
            String paymentSql =
                "INSERT INTO payments " +
                "(bill_id, payment_amount, change_amount, payment_method) " +
                "VALUES (?, ?, ?, 'CASH')";

            try (PreparedStatement ps =
                    con.prepareStatement(paymentSql)) {

                ps.setLong(1, currentBillId);
                ps.setBigDecimal(2, payment);
                ps.setBigDecimal(3, change);

                ps.executeUpdate();
            }

            // Mark bill completed
            String completeSql =
                "UPDATE bills SET status = 'PAID' " +
                "WHERE bill_id = ? AND status = 'OPEN'";

            try (PreparedStatement ps =
                    con.prepareStatement(completeSql)) {

                ps.setLong(1, currentBillId);

                if (ps.executeUpdate() != 1) {
                    throw new SQLException("Bill completion failed!");
                }
            }

            // Commit all database changes together
            con.commit();

            System.out.println(
                "\n========== PAYMENT SUCCESSFUL =========="
            );

            System.out.println("Bill Number: " + currentBillId);
            System.out.println("Bill Amount: " + finalAmount);
            System.out.println("Paid Amount: " + payment);
            System.out.println("Change: " + change);

            System.out.println("Bill completed successfully!");
            System.out.println("Inventory updated!");

            currentBillId = 0;

        } catch (Exception e) {

            rollback(con);

            System.out.println(
                "Payment failed: " + e.getMessage()
            );

        } finally {
            closeConnection(con);
        }
    }

    // =====================================
    // 8. VIEW COMPLETED BILLS
    // =====================================

    static void viewCompletedBills() {

        String sql =
            "SELECT b.bill_id, b.bill_date, " +
            "b.subtotal, b.discount_amount, b.final_amount, " +
            "p.payment_amount, p.change_amount " +
            "FROM bills b " +
            "JOIN payments p ON b.bill_id = p.bill_id " +
            "WHERE b.status = 'PAID' " +
            "ORDER BY b.bill_id";

        String countSql =
            "SELECT COUNT(*) FROM bills WHERE status = 'PAID'";

        try (Connection con = DBConnection.getConnection()) {

            System.out.println("\n========== COMPLETED BILLS ==========");

            try (PreparedStatement ps =
                    con.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {

                    System.out.println("\nBill Number: " +
                        rs.getLong("bill_id"));

                    System.out.println("Date: " +
                        rs.getTimestamp("bill_date"));

                    System.out.println("Subtotal: " +
                        rs.getBigDecimal("subtotal"));

                    System.out.println("Discount: " +
                        rs.getBigDecimal("discount_amount"));

                    System.out.println("Bill Amount: " +
                        rs.getBigDecimal("final_amount"));

                    System.out.println("Payment: " +
                        rs.getBigDecimal("payment_amount"));

                    System.out.println("Change: " +
                        rs.getBigDecimal("change_amount"));
                }
            }

            try (PreparedStatement ps =
                    con.prepareStatement(countSql);
                 ResultSet rs = ps.executeQuery()) {

                if (rs.next()) {
                    System.out.println(
                        "\nTotal Bills: " + rs.getInt(1)
                    );
                }
            }

        } catch (SQLException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    // =====================================
    // HELPER METHODS
    // =====================================

    static void rollback(Connection con) {

        if (con != null) {
            try {
                con.rollback();
            } catch (SQLException e) {
                System.out.println(
                    "Rollback Error: " + e.getMessage()
                );
            }
        }
    }

    static void closeConnection(Connection con) {

        if (con != null) {
            try {
                con.close();
            } catch (SQLException e) {
                System.out.println(
                    "Connection Close Error: " + e.getMessage()
                );
            }
        }
    }
}
