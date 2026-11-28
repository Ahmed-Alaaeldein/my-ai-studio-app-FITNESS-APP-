package com.example.foods.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object FoodDatabaseCallback {

    val NUTRIENTS = listOf(
        // General
        NutrientEntity("energy_kcal", "Calories", "kcal", "General", 1, hasData = true),
        // Protein
        NutrientEntity("protein_g", "Protein", "g", "Protein", 2, hasData = true),
        // Carbohydrates
        NutrientEntity("carbs_g", "Carbohydrates", "g", "Carbohydrates", 3, hasData = true),
        NutrientEntity("fiber_g", "Dietary Fiber", "g", "Carbohydrates", 5, hasData = true),
        NutrientEntity("sugars_g", "Sugars", "g", "Carbohydrates", 6, hasData = true),
        // Lipids
        NutrientEntity("fat_g", "Total Fat", "g", "Lipids", 4, hasData = true),
        NutrientEntity("saturated_fat_g", "Saturated Fat", "g", "Lipids", 7, hasData = true),
        // Minerals
        NutrientEntity("sodium_mg", "Sodium", "mg", "Minerals", 8, hasData = true),
        NutrientEntity("potassium_mg", "Potassium", "mg", "Minerals", 9, hasData = true),
        NutrientEntity("calcium_mg", "Calcium", "mg", "Minerals", 10, hasData = true),
        NutrientEntity("iron_mg", "Iron", "mg", "Minerals", 11, hasData = true),
        NutrientEntity("magnesium_mg", "Magnesium", "mg", "Minerals", 12, hasData = true),
        NutrientEntity("zinc_mg", "Zinc", "mg", "Minerals", 13, hasData = true),
        // Vitamins
        NutrientEntity("vitamin_c_mg", "Vitamin C", "mg", "Vitamins", 14, hasData = true),
        NutrientEntity("vitamin_d_ug", "Vitamin D", "µg", "Vitamins", 15, hasData = true),
        NutrientEntity("vitamin_b12_ug", "Vitamin B12", "µg", "Vitamins", 16, hasData = true)
    )

    private data class RawFood(
        val id: String,
        val description: String,
        val category: String,
        val portions: List<Pair<String, Double>>, // label to gramWeight
        // 16 nutrient values per 100g in exact order:
        // energy_kcal, protein_g, carbs_g, fat_g, fiber_g, sugars_g, saturated_fat_g,
        // sodium_mg, potassium_mg, calcium_mg, iron_mg, magnesium_mg, zinc_mg,
        // vitamin_c_mg, vitamin_d_ug, vitamin_b12_ug
        val n: DoubleArray
    )

    private val SAMPLE_FOODS: List<RawFood> = listOf(
        // 1. Dairy
        // S001: Sugars (4.8g) does not exceed carbs (4.8g)
        RawFood("S001", "Whole Milk (3.25% fat)", "Dairy",
            listOf("1 cup" to 244.0, "1 glass (8 fl oz)" to 240.0),
            doubleArrayOf(61.0, 3.2, 4.8, 3.3, 0.0, 4.8, 1.9, 43.0, 132.0, 113.0, 0.03, 10.0, 0.4, 0.0, 1.3, 0.45)),
        RawFood("S002", "Greek Yogurt (plain, nonfat)", "Dairy",
            listOf("1 container (170g)" to 170.0, "1 cup" to 245.0),
            doubleArrayOf(59.0, 10.2, 3.6, 0.4, 0.0, 3.2, 0.1, 36.0, 141.0, 110.0, 0.05, 11.0, 0.5, 0.0, 0.0, 0.75)),
        RawFood("S003", "Cheddar Cheese", "Dairy",
            listOf("1 slice (1 oz)" to 28.0, "1 cube (1 inch)" to 17.0),
            doubleArrayOf(403.0, 24.9, 1.3, 33.1, 0.0, 0.5, 21.1, 621.0, 98.0, 721.0, 0.68, 28.0, 3.1, 0.0, 0.6, 0.83)),
        RawFood("S004", "Cottage Cheese (low fat 2%)", "Dairy",
            listOf("1/2 cup" to 113.0, "1 cup" to 226.0),
            doubleArrayOf(81.0, 11.0, 4.8, 2.3, 0.0, 4.0, 1.4, 364.0, 104.0, 91.0, 0.14, 9.0, 0.5, 0.0, 0.1, 0.43)),

        // 2. Meat
        RawFood("S005", "Chicken Breast (boneless, skinless, raw)", "Meat",
            listOf("1 breast fillet" to 174.0, "1 tenderloin" to 45.0),
            doubleArrayOf(120.0, 22.5, 0.0, 2.6, 0.0, 0.0, 0.6, 65.0, 334.0, 11.0, 0.72, 28.0, 0.8, 0.0, 0.1, 0.34)),
        RawFood("S006", "Lean Ground Beef (90% lean / 10% fat, raw)", "Meat",
            listOf("1 patty (4 oz)" to 113.0, "1 serving (3 oz cooked)" to 85.0),
            doubleArrayOf(176.0, 20.0, 0.0, 10.0, 0.0, 0.0, 4.1, 66.0, 318.0, 18.0, 2.24, 21.0, 5.1, 0.0, 0.1, 2.15)),
        RawFood("S007", "Pork Tenderloin (raw)", "Meat",
            listOf("1 steak / cutlet" to 120.0, "1 roast slice (3 oz)" to 85.0),
            doubleArrayOf(120.0, 20.7, 0.0, 3.5, 0.0, 0.0, 1.2, 53.0, 362.0, 10.0, 0.95, 23.0, 1.9, 0.6, 0.3, 0.54)),
        RawFood("S008", "Turkey Breast (sliced deli, oven-roasted)", "Meat",
            listOf("2 slices" to 56.0, "1 slice" to 28.0),
            doubleArrayOf(104.0, 17.1, 4.2, 2.0, 0.0, 1.8, 0.5, 879.0, 281.0, 14.0, 0.93, 19.0, 1.3, 0.0, 0.1, 0.44)),

        // 3. Fish & Seafood
        RawFood("S009", "Atlantic Salmon (raw)", "Fish",
            listOf("1 fillet (6 oz)" to 170.0, "1/2 fillet" to 85.0),
            doubleArrayOf(208.0, 20.4, 0.0, 13.4, 0.0, 0.0, 3.1, 59.0, 363.0, 9.0, 0.34, 27.0, 0.4, 3.9, 11.0, 3.23)),
        RawFood("S010", "Tuna (canned in water, drained)", "Fish",
            listOf("1 can (5 oz / 142g)" to 142.0, "1 serving (3 oz)" to 85.0),
            doubleArrayOf(116.0, 25.5, 0.0, 0.8, 0.0, 0.0, 0.2, 333.0, 237.0, 11.0, 1.54, 31.0, 0.8, 0.0, 1.0, 2.99)),
        RawFood("S011", "Atlantic Cod (raw)", "Fish",
            listOf("1 fillet" to 110.0, "1 piece (3 oz)" to 85.0),
            doubleArrayOf(82.0, 17.8, 0.0, 0.7, 0.0, 0.0, 0.1, 54.0, 413.0, 16.0, 0.38, 32.0, 0.5, 1.0, 0.9, 0.91)),
        RawFood("S012", "Shrimp (cooked, steamed)", "Fish",
            listOf("1 large shrimp" to 15.0, "6 large shrimp" to 90.0, "1 cup" to 145.0),
            doubleArrayOf(99.0, 24.0, 0.2, 0.3, 0.0, 0.0, 0.1, 111.0, 259.0, 70.0, 0.51, 39.0, 1.6, 0.0, 0.0, 1.25)),

        // 4. Eggs
        RawFood("S013", "Large Whole Egg (raw)", "Eggs",
            listOf("1 large egg" to 50.0, "2 large eggs" to 100.0),
            doubleArrayOf(143.0, 12.6, 0.7, 9.5, 0.0, 0.4, 3.1, 142.0, 138.0, 56.0, 1.75, 12.0, 1.3, 0.0, 2.0, 0.89)),
        RawFood("S014", "Egg White (raw)", "Eggs",
            listOf("1 large egg white" to 33.0, "1 cup liquid whites" to 243.0),
            doubleArrayOf(52.0, 10.9, 0.7, 0.2, 0.0, 0.7, 0.0, 166.0, 163.0, 7.0, 0.08, 11.0, 0.0, 0.0, 0.0, 0.09)),

        // 5. Grains & Cereals
        RawFood("S015", "Rolled Oats (whole grain, dry)", "Grains",
            listOf("1/2 cup dry" to 40.0, "1 cup cooked" to 234.0),
            doubleArrayOf(389.0, 16.9, 66.3, 6.9, 10.6, 0.0, 1.2, 2.0, 429.0, 54.0, 4.72, 177.0, 4.0, 0.0, 0.0, 0.0)),
        RawFood("S016", "Brown Rice (long grain, cooked)", "Grains",
            listOf("1 cup cooked" to 195.0, "1/2 cup cooked" to 98.0),
            doubleArrayOf(123.0, 2.7, 25.6, 1.0, 1.6, 0.2, 0.2, 3.0, 79.0, 10.0, 0.56, 44.0, 1.2, 0.0, 0.0, 0.0)),
        RawFood("S017", "White Rice (jasmine, cooked)", "Grains",
            listOf("1 cup cooked" to 158.0, "1/2 cup cooked" to 79.0),
            doubleArrayOf(130.0, 2.4, 28.2, 0.3, 0.4, 0.1, 0.1, 1.0, 35.0, 10.0, 1.20, 12.0, 0.5, 0.0, 0.0, 0.0)),
        RawFood("S018", "Whole Wheat Bread", "Grains",
            listOf("1 slice" to 38.0, "2 slices" to 76.0),
            doubleArrayOf(247.0, 12.0, 41.3, 3.4, 6.8, 5.6, 0.7, 450.0, 254.0, 107.0, 2.50, 82.0, 1.8, 0.0, 0.0, 0.0)),
        RawFood("S019", "Quinoa (cooked)", "Grains",
            listOf("1 cup cooked" to 185.0, "1/2 cup cooked" to 93.0),
            doubleArrayOf(120.0, 4.4, 21.3, 1.9, 2.8, 0.9, 0.2, 7.0, 172.0, 17.0, 1.49, 64.0, 1.1, 0.0, 0.0, 0.0)),
        RawFood("S020", "Spaghetti Pasta (cooked)", "Grains",
            listOf("1 cup cooked" to 140.0, "2 oz dry" to 56.0),
            doubleArrayOf(158.0, 5.8, 30.9, 0.9, 1.8, 0.6, 0.2, 1.0, 44.0, 7.0, 1.28, 18.0, 0.5, 0.0, 0.0, 0.0)),

        // 6. Legumes
        RawFood("S021", "Black Beans (boiled, cooked)", "Legumes",
            listOf("1 cup cooked" to 172.0, "1/2 cup cooked" to 86.0),
            doubleArrayOf(132.0, 8.9, 23.7, 0.5, 8.7, 0.3, 0.1, 1.0, 355.0, 27.0, 2.10, 60.0, 1.1, 0.0, 0.0, 0.0)),
        RawFood("S022", "Chickpeas (garbanzo beans, cooked)", "Legumes",
            listOf("1 cup cooked" to 164.0, "1/2 cup cooked" to 82.0),
            doubleArrayOf(164.0, 8.9, 27.4, 2.6, 7.6, 4.8, 0.3, 7.0, 291.0, 49.0, 2.89, 48.0, 1.5, 1.3, 0.0, 0.0)),
        RawFood("S023", "Red Lentils (cooked)", "Legumes",
            listOf("1 cup cooked" to 198.0, "1/2 cup cooked" to 99.0),
            doubleArrayOf(116.0, 9.0, 20.1, 0.4, 7.9, 1.8, 0.1, 2.0, 369.0, 19.0, 3.33, 36.0, 1.3, 1.5, 0.0, 0.0)),
        RawFood("S024", "Firm Tofu", "Legumes",
            listOf("1/4 block" to 85.0, "1/2 cup cubed" to 126.0),
            doubleArrayOf(83.0, 9.9, 2.1, 5.3, 1.0, 0.5, 0.8, 14.0, 121.0, 282.0, 2.04, 30.0, 0.8, 0.1, 0.0, 0.0)),

        // 7. Vegetables
        RawFood("S025", "Broccoli (fresh, raw)", "Vegetables",
            listOf("1 cup chopped" to 91.0, "1 medium stalk" to 150.0),
            doubleArrayOf(34.0, 2.8, 6.6, 0.4, 2.6, 1.7, 0.1, 33.0, 316.0, 47.0, 0.73, 21.0, 0.4, 89.2, 0.0, 0.0)),
        RawFood("S026", "Baby Spinach (fresh, raw)", "Vegetables",
            listOf("1 cup" to 30.0, "1 bag (6 oz)" to 170.0),
            doubleArrayOf(23.0, 2.9, 3.6, 0.4, 2.2, 0.4, 0.1, 79.0, 558.0, 99.0, 2.71, 79.0, 0.5, 28.1, 0.0, 0.0)),
        RawFood("S027", "Carrot (raw)", "Vegetables",
            listOf("1 medium carrot" to 61.0, "1 large carrot" to 72.0),
            doubleArrayOf(41.0, 0.9, 9.6, 0.2, 2.8, 4.7, 0.0, 69.0, 320.0, 33.0, 0.30, 12.0, 0.2, 5.9, 0.0, 0.0)),
        RawFood("S028", "Sweet Potato (baked in skin)", "Vegetables",
            listOf("1 medium potato" to 114.0, "1 cup mashed" to 255.0),
            doubleArrayOf(90.0, 2.0, 20.7, 0.2, 3.3, 6.5, 0.0, 36.0, 475.0, 38.0, 0.69, 27.0, 0.3, 19.6, 0.0, 0.0)),
        RawFood("S029", "Red Bell Pepper (raw)", "Vegetables",
            listOf("1 medium pepper" to 119.0, "1 cup chopped" to 149.0),
            doubleArrayOf(31.0, 1.0, 6.0, 0.3, 2.1, 4.2, 0.0, 4.0, 211.0, 7.0, 0.43, 12.0, 0.3, 127.7, 0.0, 0.0)),
        RawFood("S030", "Cucumber (with peel, raw)", "Vegetables",
            listOf("1/2 cucumber" to 100.0, "1 cup sliced" to 104.0),
            doubleArrayOf(15.0, 0.7, 3.6, 0.1, 0.5, 1.7, 0.0, 2.0, 147.0, 16.0, 0.28, 13.0, 0.2, 2.8, 0.0, 0.0)),
        RawFood("S031", "Tomato (red ripe, raw)", "Vegetables",
            listOf("1 medium tomato" to 123.0, "1 slice" to 20.0),
            doubleArrayOf(18.0, 0.9, 3.9, 0.2, 1.2, 2.6, 0.0, 5.0, 237.0, 10.0, 0.27, 11.0, 0.2, 13.7, 0.0, 0.0)),

        // 8. Fruit
        RawFood("S032", "Banana (fresh, raw)", "Fruit",
            listOf("1 medium (7\" to 8\")" to 118.0, "1 small" to 101.0, "1 large" to 136.0),
            doubleArrayOf(89.0, 1.1, 22.8, 0.3, 2.6, 12.2, 0.1, 1.0, 358.0, 5.0, 0.26, 27.0, 0.2, 8.7, 0.0, 0.0)),
        RawFood("S033", "Apple (Gala or Fuji, with skin, raw)", "Fruit",
            listOf("1 medium apple" to 182.0, "1 cup sliced" to 109.0),
            doubleArrayOf(52.0, 0.3, 13.8, 0.2, 2.4, 10.4, 0.0, 1.0, 107.0, 6.0, 0.12, 5.0, 0.0, 4.6, 0.0, 0.0)),
        RawFood("S034", "Blueberries (fresh, raw)", "Fruit",
            listOf("1 cup" to 148.0, "1 handful (1/2 cup)" to 74.0),
            doubleArrayOf(57.0, 0.7, 14.5, 0.3, 2.4, 9.9, 0.0, 1.0, 77.0, 6.0, 0.28, 6.0, 0.2, 9.7, 0.0, 0.0)),
        RawFood("S035", "Navel Orange (fresh, raw)", "Fruit",
            listOf("1 medium orange" to 131.0, "1 cup sections" to 180.0),
            doubleArrayOf(47.0, 0.9, 11.8, 0.1, 2.4, 9.4, 0.0, 0.0, 181.0, 40.0, 0.10, 10.0, 0.1, 53.2, 0.0, 0.0)),
        RawFood("S036", "Strawberries (fresh, raw)", "Fruit",
            listOf("1 cup whole" to 144.0, "1 large strawberry" to 18.0),
            doubleArrayOf(32.0, 0.7, 7.7, 0.3, 2.0, 4.9, 0.0, 1.0, 153.0, 16.0, 0.41, 13.0, 0.1, 58.8, 0.0, 0.0)),
        RawFood("S037", "Avocado (Hass, raw)", "Fruit",
            listOf("1/2 avocado" to 100.0, "1 whole avocado" to 201.0),
            doubleArrayOf(160.0, 2.0, 8.5, 14.7, 6.7, 0.7, 2.1, 7.0, 485.0, 12.0, 0.55, 29.0, 0.6, 10.0, 0.0, 0.0)),

        // 9. Nuts & Seeds
        RawFood("S038", "Almonds (whole, raw)", "Nuts",
            listOf("1 oz (23 almonds)" to 28.0, "1/4 cup" to 36.0),
            doubleArrayOf(579.0, 21.2, 21.6, 49.9, 12.5, 4.4, 3.8, 1.0, 733.0, 269.0, 3.71, 270.0, 3.1, 0.0, 0.0, 0.0)),
        RawFood("S039", "Walnuts (halves, raw)", "Nuts",
            listOf("1 oz (14 halves)" to 28.0, "1/4 cup chopped" to 30.0),
            doubleArrayOf(654.0, 15.2, 13.7, 65.2, 6.7, 2.6, 6.1, 2.0, 441.0, 98.0, 2.91, 158.0, 3.1, 1.3, 0.0, 0.0)),
        RawFood("S040", "Peanut Butter (creamy, no added sugar)", "Nuts",
            listOf("2 tbsp" to 32.0, "1 tbsp" to 16.0),
            doubleArrayOf(588.0, 25.1, 20.0, 50.4, 6.0, 6.3, 9.6, 17.0, 649.0, 43.0, 1.87, 154.0, 2.9, 0.0, 0.0, 0.0)),
        RawFood("S041", "Chia Seeds (dried)", "Nuts",
            listOf("1 tbsp" to 12.0, "2 tbsp" to 24.0),
            doubleArrayOf(486.0, 16.5, 42.1, 30.7, 34.4, 0.0, 3.3, 16.0, 407.0, 631.0, 7.72, 335.0, 4.6, 1.6, 0.0, 0.0)),

        // 10. Oils & Fats
        RawFood("S042", "Extra Virgin Olive Oil", "Oils",
            listOf("1 tbsp" to 14.0, "1 tsp" to 4.5),
            doubleArrayOf(884.0, 0.0, 0.0, 100.0, 0.0, 0.0, 13.8, 2.0, 1.0, 1.0, 0.56, 0.0, 0.0, 0.0, 0.0, 0.0)),
        RawFood("S043", "Salted Butter", "Oils",
            listOf("1 tbsp" to 14.2, "1 pat" to 5.0),
            doubleArrayOf(717.0, 0.9, 0.1, 81.1, 0.0, 0.1, 51.4, 643.0, 24.0, 24.0, 0.02, 2.0, 0.1, 0.0, 1.5, 0.17)),
        RawFood("S044", "Coconut Oil (virgin)", "Oils",
            listOf("1 tbsp" to 14.0, "1 tsp" to 4.5),
            doubleArrayOf(862.0, 0.0, 0.0, 100.0, 0.0, 0.0, 86.5, 0.0, 0.0, 1.0, 0.05, 0.0, 0.0, 0.0, 0.0, 0.0)),

        // 11. Drinks
        RawFood("S045", "Black Coffee (brewed, unsweetened)", "Drinks",
            listOf("1 cup (8 fl oz)" to 240.0, "1 mug (12 fl oz)" to 355.0),
            doubleArrayOf(1.0, 0.1, 0.0, 0.0, 0.0, 0.0, 0.0, 2.0, 49.0, 2.0, 0.01, 3.0, 0.0, 0.0, 0.0, 0.0)),
        RawFood("S046", "Green Tea (brewed, unsweetened)", "Drinks",
            listOf("1 cup (8 fl oz)" to 240.0, "1 teapot (16 fl oz)" to 480.0),
            doubleArrayOf(1.0, 0.2, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 27.0, 0.0, 0.02, 2.0, 0.0, 0.0, 0.0, 0.0)),
        RawFood("S047", "Fresh Orange Juice", "Drinks",
            listOf("1 cup (8 fl oz)" to 248.0, "1 small glass (6 fl oz)" to 186.0),
            doubleArrayOf(45.0, 0.7, 10.4, 0.2, 0.2, 8.4, 0.0, 1.0, 200.0, 11.0, 0.20, 11.0, 0.1, 50.0, 0.0, 0.0)),
        RawFood("S048", "Whey Protein Shake (powder in water)", "Drinks",
            listOf("1 scoop (30g)" to 30.0, "2 scoops (60g)" to 60.0),
            doubleArrayOf(370.0, 80.0, 6.7, 3.3, 0.0, 3.3, 1.7, 160.0, 480.0, 450.0, 1.20, 60.0, 1.5, 0.0, 0.0, 1.50)),

        // 12. Snacks
        RawFood("S049", "Dark Chocolate (70% cocoa)", "Snacks",
            listOf("1 square" to 10.0, "1 bar (100g)" to 100.0),
            doubleArrayOf(598.0, 7.8, 45.9, 42.6, 10.9, 24.0, 24.5, 20.0, 715.0, 73.0, 11.90, 228.0, 3.3, 0.0, 0.0, 0.28)),
        RawFood("S050", "Hummus (classic dip)", "Snacks",
            listOf("2 tbsp" to 30.0, "1/4 cup" to 60.0),
            doubleArrayOf(166.0, 7.9, 14.3, 9.6, 6.0, 0.3, 1.4, 379.0, 228.0, 38.0, 2.44, 71.0, 1.8, 0.0, 0.0, 0.0))
    )

    /**
     * Pre-populates the database from background coroutine on Dispatchers.IO.
     * Uses a single @Transaction DAO call.
     */
    suspend fun seedDatabaseIfEmpty(foodDao: FoodDao) {
        withContext(Dispatchers.IO) {
            val count = foodDao.getFoodCount()
            if (count > 0) return@withContext

            val foods = mutableListOf<FoodEntity>()
            val ftsList = mutableListOf<FoodFtsEntity>()
            val portions = mutableListOf<FoodPortionEntity>()
            val foodNutrients = mutableListOf<FoodNutrientEntity>()

            SAMPLE_FOODS.forEach { raw ->
                foods.add(FoodEntity(id = raw.id, description = raw.description, category = raw.category, source = "SAMPLE"))
                ftsList.add(FoodFtsEntity(description = raw.description, foodId = raw.id))

                raw.portions.forEachIndexed { portionIndex, portion ->
                    portions.add(
                        FoodPortionEntity(
                            foodId = raw.id,
                            label = portion.first,
                            gramWeight = portion.second,
                            sortOrder = portionIndex
                        )
                    )
                }

                NUTRIENTS.forEachIndexed { nutrientIndex, nutrient ->
                    val value = if (nutrientIndex < raw.n.size) raw.n[nutrientIndex] else 0.0
                    foodNutrients.add(
                        FoodNutrientEntity(
                            foodId = raw.id,
                            nutrientKey = nutrient.key,
                            amountPer100g = value
                        )
                    )
                }
            }

            // Single @Transaction DAO call
            foodDao.insertAllFoodReferenceData(
                nutrients = NUTRIENTS,
                foods = foods,
                foodsFts = ftsList,
                portions = portions,
                foodNutrients = foodNutrients
            )
        }
    }
}
