package mygame;

import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import javax.imageio.ImageIO;
import javax.swing.*;
import mygame.characters.Player;
import mygame.characters.Zombie;
import mygame.items.Item;
import mygame.vocab.Vocabulary;



public class GamePanel extends JPanel implements ActionListener {

    // --------------------------------------------
    // FIELDS
    // --------------------------------------------

    private Player player;
    private Zombie zombie;
    private boolean gameOver;
    private int timeCounter;
    private Difficulty difficulty;
    private int zombiesDefeated;
    // คิวลำดับคำถามแบบสุ่ม (ไม่ซ้ำ ไม่เรียง)
    private java.util.List<Integer> easyOrder  = new java.util.ArrayList<>();
    private java.util.List<Integer> vocabOrder = new java.util.ArrayList<>();
    private int easyPtr  = 0;
    private int vocabPtr = 0;


    // We'll store all CSV lines as Vocabulary objects
    private Vocabulary[] vocabList;
    private Vocabulary currentQuestion;
    private String[] answerChoices;
    private final Random rand = new Random();

    // Q&A UI elements
    private JLabel englishWordLabel;
    private JButton choice1Button;
    private JButton choice2Button;
    private JButton restartButton; // "Play Again" button

    private Timer gameTimer; // Main game loop timer

    // Images
    private Image bgImg;
    private Image playerImg;
    private Image[] playerFrames = new Image[2];
    private int playerFrameIndex = 0;

    // If you want more frames for "shoot" or "heal", add them as needed
    private Image[] playerShoot = new Image[3];

    private Image[] zombieFrames = new Image[4];
    private Image zombieImg;
    private int currentFrame = 0;

    // Additional images for animations
    private Image shootImg;
    private Image diezombie;
    private Image playerheal;

    // Constants for sprite sizes
    private static final int PLAYER_WIDTH  = 500;
    private static final int PLAYER_HEIGHT = 540;
    private static final int ZOMBIE_WIDTH  = 600;
    private static final int ZOMBIE_HEIGHT = 660;

    // Positioning
    private static final int HORIZONTAL_SEPARATION = 200;
    private int currentSeparation;

    // Resource paths inside the JAR
    private static final String CSV_RESOURCE = "/assets/vocab.csv"; 
    private static final String CSV_RESOURCE_EASY = "/assets/mid_school_vocab_500_two_translations.csv";
    private static final String BG_RESOURCE  = "/assets/background_2.png";

    // Overlays
    private JPanel gameOverPanel;
    private JButton playAgainBtn;
    private JButton lobbyBtn;

    // Background music
    private SoundManager bgMusic;

    // Wrong answer penalty
    private static final int WRONG_ANSWER_PENALTY = 20;
    private int zombieTimeLimit; // in ms, set based on difficulty

    // For item bar
    private JPanel itemBarPanel;
    private List<Item> inventory = new ArrayList<>();

    // Fonts
    private Font titleFont;
    private Font buttonFont;
    private Font thaiFontButtons;
    private Font statusFont;
    private Font customFont;

    private Image gameOverBgImg;

    // For short animations after correct / using items
    private long lastAnswerTime = 0;  
    private static final long ANSWER_DELAY = 220;

    private boolean gameOverCalled = false;


    // --- reveal / wrong-answer animation state ---
    private boolean revealActive = false;
    private long revealStart = 0L;
    private static final long REVEAL_MS = 1200;

    private String correctToReveal = null;
    private JButton correctBtnRef = null, wrongBtnRef = null;

    private int zombieShakeX = 0;        // px
    private static final int SHAKE_AMP = 10;

    private Font pickFontFor(String text, int size, int style) {
        // ลอง customFont ก่อน
        if (customFont != null && customFont.canDisplayUpTo(text) == -1)
            return customFont.deriveFont(style, size);

        // จากที่คุณมีอยู่แล้ว thaiFontButtons น่าจะมี glyph ไทย
        if (thaiFontButtons != null && thaiFontButtons.canDisplayUpTo(text) == -1)
            return thaiFontButtons.deriveFont(style, size);

        // สำรองที่ชัวร์บน Windows
        Font fallback = new Font("Tahoma", Font.BOLD, size);
        if (fallback.canDisplayUpTo(text) == -1) return fallback;

        // เผื่อสุดท้ายจริง ๆ
        return new Font("Dialog", Font.BOLD, size);
    }

    // --------------------------------------------
    // CONSTRUCTOR
    // --------------------------------------------

    public GamePanel(Difficulty difficulty) {
        this.difficulty = difficulty;

        // Basic layout
        setLayout(null);
        setFocusable(true);
        requestFocus();

        // Start music
        bgMusic = new SoundManager("/assets/BGM.wav");
        bgMusic.play(true);

        // UI + data
        createUIComponents();
        loadImages();      
        loadCSVData();
        resetQuestionOrder();     
        createInventory(); 
        createItemBarPanel(); 

        initGame(); // set stats, pick question

        // Attempt to load custom font if available
        try {
            customFont = Font.createFont(
                Font.TRUETYPE_FONT,
                getClass().getResourceAsStream("/assets/PressStart2P-Regular.ttf")
            ).deriveFont(24f);

            GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
            ge.registerFont(customFont);

        } catch (IOException | FontFormatException e) {
            e.printStackTrace();
            // fallback is okay if we can't load
        }

        // ~60 FPS
        gameTimer = new Timer(16, e -> {
            if (!gameOver) {
                updateGame();
                repaint();
            }
        });
        gameTimer.start();
    }

    // --------------------------------------------
    // CREATE INVENTORY & ITEM BAR
    // --------------------------------------------

    private void createInventory() {
        inventory.clear();

        if (this.difficulty == Difficulty.EASY) {
            // example: 2 copies each
            inventory.add(new Item.MedKit());
            inventory.add(new Item.MedKit());
            inventory.add(new Item.EnergyDrink());
            inventory.add(new Item.EnergyDrink());
        } 
        else if (this.difficulty == Difficulty.MEDIUM) {
            // example: 1 copy each
            inventory.add(new Item.MedKit());
            inventory.add(new Item.EnergyDrink());
        }
        // HARD => no items
    }

    private void createItemBarPanel() {
        itemBarPanel = new JPanel(null);
        itemBarPanel.setOpaque(false);

        int xPos = 0;
        for (Item item : inventory) {
            JButton itemBtn = createItemButton(item);
            itemBtn.setBounds(xPos, 0, 60, 60);
            itemBarPanel.add(itemBtn);
            xPos += 70;
        }
        add(itemBarPanel);
    }

    private JButton createItemButton(Item item) {
        // load icon from resource
        ImageIcon icon = null;
        try {
            Image raw = ImageIO.read(getClass().getResource(item.getImagePath()));
            Image scaled = raw.getScaledInstance(60, 60, Image.SCALE_SMOOTH);
            icon = new ImageIcon(scaled);
        } catch (Exception e) {
            e.printStackTrace();
        }

        JButton btn = new JButton(item.getItemName(), icon);
        btn.setVerticalTextPosition(SwingConstants.BOTTOM);
        btn.setHorizontalTextPosition(SwingConstants.CENTER);

        // On click => use item once
        btn.addActionListener(e -> {
            System.out.println("Using " + item.getItemName());
            item.useItem(player);

            inventory.remove(item);
            itemBarPanel.remove(btn);

            itemBarPanel.revalidate();
            itemBarPanel.repaint();

            // Show heal or something
            playerImg = playerheal;
            lastAnswerTime = System.currentTimeMillis();
            repaint();
        });
        return btn;
    }

    // --------------------------------------------
    // CSV / VOCAB LOADING
    // --------------------------------------------

    private void resetQuestionOrder() {
        if (difficulty == Difficulty.EASY) {
            easyOrder.clear();
            easyPtr = 0;
            if (easyList != null) {
                for (int i = 0; i < easyList.length; i++) easyOrder.add(i);
                java.util.Collections.shuffle(easyOrder, rand);
            }
        } else {
            vocabOrder.clear();
            vocabPtr = 0;
            if (vocabList != null) {
                for (int i = 0; i < vocabList.length; i++) vocabOrder.add(i);
                java.util.Collections.shuffle(vocabOrder, rand);
            }
        }
    }

    // ===== ใส่ไว้ใน GamePanel (ตรงกับส่วนฟิลด์) =====
    private static class EasyQA {
        String eng, thai1, thai2, correct;
        EasyQA(String eng, String t1, String t2, String correct) {
            this.eng = eng; this.thai1 = t1; this.thai2 = t2; this.correct = correct;
        }
    }

    private EasyQA[] easyList;  // ใช้เฉพาะโหมด EASY

    private String csvPathFor(Difficulty d) {
        return switch (d) {
            case HARD   -> "/assets/vocab.csv";
            case MEDIUM -> "/assets/vocab.csv";
            case EASY   -> "/assets/mid_school_vocab_500_two_translations.csv";
        };
    }


    // ===== แทนที่ loadCSVData() เดิมทั้งฟังก์ชัน =====
    private void loadCSVData() {
        String csvPath = csvPathFor(this.difficulty);

        if (this.difficulty == Difficulty.EASY) {
            easyList = readEasyCSV(csvPath);
            if (easyList == null || easyList.length == 0) {
                System.err.println("No easy vocab in: " + csvPath);
                // fallback เผื่อไม่ล่ม
                easyList = new EasyQA[] {
                    new EasyQA("abandon", "ละทิ้ง", "อนุญาต", "ละทิ้ง")
                };
            }
            // โหมด EASY ไม่ใช้ vocabList
            vocabList = null;
        } else {
            vocabList = readVocabularyFromResource(csvPath); // ฟังก์ชันเดิมของคุณ
            if (vocabList == null || vocabList.length == 0) {
                System.err.println("No vocab in: " + csvPath);
                vocabList = new Vocabulary[] {
                    new Vocabulary("Apple", "แอปเปิ้ล", new String[]{})
                };
            }
            // โหมด MEDIUM/HARD ไม่ใช้ easyList
            easyList = null;
        }
    }


    // ===== ใส่ใน GamePanel =====
    private EasyQA[] readEasyCSV(String resourcePath) {
        try (InputStream in = getClass().getResourceAsStream(resourcePath)) {
            if (in == null) {
                System.err.println("CSV not found: " + resourcePath);
                return null;
            }
            BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            boolean header = true;
            java.util.List<EasyQA> list = new ArrayList<>();
            while ((line = br.readLine()) != null) {
                if (header) { header = false; continue; }
                // Word, Thai Meaning 1, Thai Meaning 2, Correct Meaning
                String[] p = line.split(",", -1);
                if (p.length < 4) continue;
                String eng = p[0].trim();
                String t1  = p[1].trim();
                String t2  = p[2].trim();
                String cor = p[3].trim();
                // ป้องกันข้อมูลไม่ตรง: ให้ correct ต้องเท่ากับ t1 หรือ t2 เท่านั้น
                if (!cor.equals(t1) && !cor.equals(t2)) {
                    System.err.println("Skip row (correct not in choices): " + line);
                    continue;
                }
                list.add(new EasyQA(eng, t1, t2, cor));
            }
            return list.isEmpty() ? null : list.toArray(new EasyQA[0]);
        } catch (IOException e) {
            e.printStackTrace();
            return null;
        }
    }



    /**
     * Reads CSV from the resource in your JAR at /assets/vocab.csv
     */
    private Vocabulary[] readVocabularyFromResource(String resourcePath) {
        // Attempt to read from inside the jar
        try (InputStream in = getClass().getResourceAsStream(resourcePath)) {
            if (in == null) {
                System.err.println("CSV resource not found: " + resourcePath);
                return null;
            }
            BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            
            String line;
            List<Vocabulary> list = new ArrayList<>();
            boolean isHeader = true;
            while ((line = br.readLine()) != null) {
                if (isHeader) {
                    isHeader = false;
                    continue;
                }
                String[] parts = line.split(",", 2);
                if (parts.length == 2) {
                    String eng = parts[0].trim();
                    String thai = parts[1].trim();
                    list.add(new Vocabulary(eng, thai, new String[]{}));
                }
            }
            return list.isEmpty() ? null : list.toArray(new Vocabulary[0]);

        } catch (IOException e) {
            e.printStackTrace();
            return null;
        }
    }

    // --------------------------------------------
    // CREATE UI COMPONENTS & FONTS
    // --------------------------------------------

    private void createUIComponents() {
        // Setup fallback fonts
        titleFont = new Font("Arial", Font.BOLD, 42);
        buttonFont = new Font("Arial", Font.BOLD, 20);

        thaiFontButtons = new Font("Angsana New", Font.BOLD, 28);
        if (!isFontAvailable("Angsana New")) {
            thaiFontButtons = new Font("TH Sarabun New", Font.BOLD, 28);
            if (!isFontAvailable("TH Sarabun New")) {
                thaiFontButtons = new Font("Tahoma", Font.BOLD, 28);
            }
        }

        statusFont = new Font("Arial", Font.PLAIN, 18);

        // Q&A label
        englishWordLabel = new JLabel("English Word: ???", SwingConstants.CENTER);
        englishWordLabel.setForeground(Color.WHITE);
        englishWordLabel.setFont(titleFont);
        add(englishWordLabel);

        // Answer choice buttons
        choice1Button = createAnswerButton("Choice1", 0, 0);
        choice2Button = createAnswerButton("Choice2", 0, 0);

        // Restart (Play Again) hidden
        restartButton = new JButton("Play Again");
        restartButton.setFont(buttonFont);
        restartButton.setBounds(0, 0, 150, 40);
        restartButton.addActionListener(e -> {
            initGame();
            restartButton.setVisible(false);
        });
        restartButton.setVisible(false);
        add(restartButton);

        // On window resize => reposition elements
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                repositionButtons();
            }
        });
    }

    private boolean isFontAvailable(String fontName) {
        Font[] fonts = GraphicsEnvironment.getLocalGraphicsEnvironment().getAllFonts();
        for (Font f : fonts) {
            if (f.getFontName().equals(fontName)) {
                return true;
            }
        }
        return false;
    }

    private JButton createAnswerButton(String text, int x, int y) {
        JButton btn = new JButton(text);
        btn.setFont(thaiFontButtons);
        btn.setBounds(x, y, 180, 50);
        btn.addActionListener(this);
        add(btn);
        return btn;
    }

    // --------------------------------------------
    // REPOSITION UI ON RESIZE
    // --------------------------------------------

    private void repositionButtons() {
        int panelWidth  = getWidth();
        int panelHeight = getHeight();

        // Q&A button sizes
        int buttonWidth   = 300;
        int buttonHeight  = 120;
        int buttonSpacing = 200;

        // English word label top-center
        int labelWidth  = 3000;
        int labelHeight = 190;
        englishWordLabel.setBounds(
            (panelWidth - labelWidth) / 2,
            50,
            labelWidth,
            labelHeight
        );

        // Position Q&A at bottom center
        int totalButtonsWidth = (buttonWidth * 2) + buttonSpacing;
        int startX = (panelWidth - totalButtonsWidth) / 2;
        int buttonY = panelHeight - 180;

        choice1Button.setBounds(startX, buttonY, buttonWidth, buttonHeight);
        choice2Button.setBounds(startX + buttonWidth + buttonSpacing, buttonY, buttonWidth, buttonHeight);

        // Restart button in center if game over
        int rbWidth  = 200;
        int rbHeight = 60;
        restartButton.setBounds(
            (panelWidth - rbWidth) / 2,
            panelHeight / 2 + 50,
            rbWidth,
            rbHeight
        );

        int fontSize = Math.max(24, panelWidth / 20);
        englishWordLabel.setFont(new Font("Arial", Font.BOLD, fontSize));
        englishWordLabel.setForeground(Color.YELLOW);

        // Position itemBarPanel top-right
        if (itemBarPanel != null) {
            int itemBarWidth  = inventory.size() * 70;
            int itemBarHeight = 60;
            int barX = panelWidth - (itemBarWidth + 20);
            int barY = 10;
            itemBarPanel.setBounds(barX, barY, itemBarWidth, itemBarHeight);
        }
    }

    // --------------------------------------------
    // LOAD IMAGES VIA getResource
    // --------------------------------------------

    private void loadImages() {
        // read background from resource in jar
        bgImg = loadImageResource(BG_RESOURCE);

        // Player frames
        playerFrames[0] = loadAndScaleImageResource("/assets/player.png",  PLAYER_WIDTH, PLAYER_HEIGHT);
        playerFrames[1] = loadAndScaleImageResource("/assets/player1.png", PLAYER_WIDTH, PLAYER_HEIGHT);
        playerImg = playerFrames[0];

        playerShoot[0] = loadAndScaleImageResource("/assets/shoot.png",  PLAYER_WIDTH, PLAYER_HEIGHT);
        playerShoot[1] = loadAndScaleImageResource("/assets/shoot.png",  PLAYER_WIDTH, PLAYER_HEIGHT);
        playerShoot[2] = loadAndScaleImageResource("/assets/shoot.png",  PLAYER_WIDTH, PLAYER_HEIGHT);

        // Zombie frames
        zombieFrames[0] = loadAndScaleImageResource("/assets/Zombie.png",  ZOMBIE_WIDTH, ZOMBIE_HEIGHT);
        zombieFrames[1] = loadAndScaleImageResource("/assets/Zombie1.png", ZOMBIE_WIDTH, ZOMBIE_HEIGHT);
        zombieFrames[2] = loadAndScaleImageResource("/assets/Zombie2.png", ZOMBIE_WIDTH, ZOMBIE_HEIGHT);
        zombieFrames[3] = loadAndScaleImageResource("/assets/Zombie3.png", ZOMBIE_WIDTH, ZOMBIE_HEIGHT);
        zombieImg = zombieFrames[0];

        playerheal = loadAndScaleImageResource("/assets/heal.png", PLAYER_WIDTH, PLAYER_HEIGHT);
        diezombie  = loadAndScaleImageResource("/assets/diezom.png", ZOMBIE_WIDTH, ZOMBIE_HEIGHT);
        shootImg   = loadAndScaleImageResource("/assets/shoot.png", PLAYER_WIDTH, PLAYER_HEIGHT);

        gameOverBgImg = loadAndScaleImageResource("/assets/over.png", 800, 600);
    }

    /**
     * Loads an image from a resource path in the jar.
     * e.g. "/assets/player.png"
     */
    private Image loadImageResource(String resourcePath) {
        try {
            return ImageIO.read(getClass().getResource(resourcePath));
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Image not found (resource): " + resourcePath);
            return null;
        }
    }

    private Image loadAndScaleImageResource(String resourcePath, int w, int h) {
        Image img = loadImageResource(resourcePath);
        if (img == null) return null;
        return img.getScaledInstance(w, h, Image.SCALE_SMOOTH);
    }

    // --------------------------------------------
    // GAME INIT
    // --------------------------------------------

    private void initGame() {
        gameOver = false;
        timeCounter = 0;
        zombiesDefeated = 0;

        // time limit depends on difficulty
        zombieTimeLimit = (difficulty == Difficulty.HARD)   ? 5000 :
                          (difficulty == Difficulty.MEDIUM) ? 10000 :
                                                               15000;

        currentSeparation = HORIZONTAL_SEPARATION;

        // set player HP based on difficulty
        int pHp = (difficulty == Difficulty.HARD)   ? 40 :
                  (difficulty == Difficulty.MEDIUM) ? 80 :
                                                      120;
        player = new Player("Hero", pHp, 0, 0, 0);

        // minimal zombie HP
        zombie = new Zombie("Zombie", 1, 0, 0, 0);

        // Hide restart
        if (restartButton != null) {
            restartButton.setVisible(false);
        }
        enableAnswerButtons(true);

        loadNewQuestion();
    }

    private void enableAnswerButtons(boolean enable) {
        choice1Button.setEnabled(enable);
        choice2Button.setEnabled(enable);
    }

    // ===== แทนที่ loadNewQuestion() เดิมทั้งฟังก์ชัน =====
    private void loadNewQuestion() {
        if (difficulty == Difficulty.EASY) {
            if (easyList == null || easyList.length == 0) {
                englishWordLabel.setText("No vocab data!");
                choice1Button.setText("(No data)");
                choice2Button.setText("(No data)");
                currentQuestion = null;
                enableAnswerButtons(false);
                return;
            }


            // ถ้าหมดรอบแล้วก็ reshuffle ใหม่รอบถัดไป
            if (easyPtr >= easyOrder.size()) {
                resetQuestionOrder();
            }
            int idx = easyOrder.get(easyPtr++);     // <<< ไม่ซ้ำ ไม่เรียง
            EasyQA qa = easyList[idx];
            englishWordLabel.setText(qa.eng);

            String[] opts = new String[]{ qa.thai1, qa.thai2 };
            if (rand.nextBoolean()) { String t = opts[0]; opts[0]=opts[1]; opts[1]=t; }

            choice1Button.setText(opts[0]);
            choice2Button.setText(opts[1]);
            currentQuestion = new Vocabulary(qa.eng, qa.correct, new String[]{});

        } else {
            if (vocabList == null || vocabList.length == 0) { /* disable buttons & return */ }

            if (vocabPtr >= vocabOrder.size()) {
                resetQuestionOrder();
            }
            int correctIndex = vocabOrder.get(vocabPtr++);  // <<< ไม่ซ้ำ ไม่เรียง
            Vocabulary correctV = vocabList[correctIndex];
            englishWordLabel.setText(correctV.getEnglishWord());
            String correctWord = correctV.getCorrectTranslation();

            // สุ่มคำผิดจากทั้งลิสต์ (หลีกเลี่ยงชนกับ correctIndex)
            String wrongWord = correctWord;
            if (vocabList.length > 1) {
                int wrongIndex;
                do { wrongIndex = rand.nextInt(vocabList.length); }
                while (wrongIndex == correctIndex);
                wrongWord = vocabList[wrongIndex].getCorrectTranslation();
            }

            String[] opts = new String[]{ correctWord, wrongWord };
            if (rand.nextBoolean()) { String t=opts[0]; opts[0]=opts[1]; opts[1]=t; }

            englishWordLabel.setText(correctV.getEnglishWord());
            choice1Button.setText(opts[0]);
            choice2Button.setText(opts[1]);
            currentQuestion = new Vocabulary(correctV.getEnglishWord(), correctWord, new String[]{});
        }

        // ตกแต่งปุ่ม (ใช้ร่วมได้)
        choice1Button.setBackground(Color.BLACK);
        choice1Button.setForeground(Color.WHITE);
        choice1Button.setBorder(BorderFactory.createLineBorder(Color.WHITE, 2));
        choice1Button.setFocusPainted(false);

        choice2Button.setBackground(Color.BLACK);
        choice2Button.setForeground(Color.WHITE);
        choice2Button.setBorder(BorderFactory.createLineBorder(Color.WHITE, 2));
        choice2Button.setFocusPainted(false);
    }

    // --------------------------------------------
    // MAIN GAME LOOP
    // --------------------------------------------

    private void updateGame() {
        // small delay for animations
        if (System.currentTimeMillis() - lastAnswerTime < ANSWER_DELAY) {
            return;
        }
        if (revealActive) {
            long el = System.currentTimeMillis() - revealStart;

            // เขย่าซอมบี้เล็กน้อย
            zombieShakeX = (int) Math.round(Math.sin(el * 0.05) * SHAKE_AMP);

            if (el >= REVEAL_MS) {
                // จบการเฉลย → เคลียร์สถานะ / กลับสไตล์ปุ่ม
                revealActive = false;
                zombieShakeX = 0;

                if (correctBtnRef != null) correctBtnRef.setBorder(BorderFactory.createLineBorder(Color.WHITE, 2));
                if (wrongBtnRef   != null) wrongBtnRef.setBorder(BorderFactory.createLineBorder(Color.WHITE, 2));
                correctBtnRef = wrongBtnRef = null;

                enableAnswerButtons(true);
                loadNewQuestion();
            }
            // ระหว่างเฉลยไม่ให้เคาน์เตอร์เดินเข้าหาผู้เล่น
            repaint();
            return;
        }

        player.update();
        zombie.update();

        timeCounter += 16; // approximate frame time

        float progressPercent = (float) timeCounter / zombieTimeLimit;
        currentSeparation = Math.max(0, (int)(HORIZONTAL_SEPARATION * (1 - progressPercent)));

        // animate zombie frames
        if (timeCounter % 64 == 0) {
            currentFrame = (currentFrame + 1) % 4;
            zombieImg = zombieFrames[currentFrame];
        }

        // animate player frames
        if (timeCounter % 20 == 0) {
            playerFrameIndex = (playerFrameIndex + 1) % 2;
            playerImg = playerFrames[playerFrameIndex];
        }

        // if zombie reaches the player
        if (currentSeparation <= 0) {
            player.takeDamage(20);
            timeCounter = 0;
            currentSeparation = HORIZONTAL_SEPARATION;

            if (!player.isAlive()) {
                gameOver = true;
                showGameOver();
            } else {
                loadNewQuestion();
            }
        }
    }

    // --------------------------------------------
    // BUTTON ACTIONS
    // --------------------------------------------

    @Override
    public void actionPerformed(ActionEvent e) {
        if (gameOver) return;

        Object src = e.getSource();
        if (src == choice1Button || src == choice2Button) {
            String selected = ((JButton) src).getText();  // อ่านคำตอบจากปุ่ม
            if (currentQuestion != null) {                // กัน NPE ถ้าไม่มีคำถาม
                checkAnswer(selected);
            }
        } else if (src == restartButton) {
            initGame();
        }
    }


    private void checkAnswer(String selected) {
        String correct = currentQuestion.getCorrectTranslation();
        if (selected.equals(correct)) {
            // award points based on difficulty
            int points = 0;
            if (this.difficulty == Difficulty.EASY) {
                points = 10;
            } else if (this.difficulty == Difficulty.MEDIUM) {
                points = 20;
            } else if (this.difficulty == Difficulty.HARD) {
                points = 30;
            }

            player.increaseScore(points);
            zombiesDefeated++;

            timeCounter = 0;
            currentSeparation = HORIZONTAL_SEPARATION;

            // short "shoot" animation
            playerImg = shootImg;
            zombieImg = diezombie;
            lastAnswerTime = System.currentTimeMillis();

            loadNewQuestion();
        } else {
            // โดนดาเมจ + รีเซ็ตเวลาเข้าหาตัวละคร
            player.takeDamage(WRONG_ANSWER_PENALTY);
            timeCounter = 0;
            currentSeparation = HORIZONTAL_SEPARATION;

            if (!player.isAlive()) { gameOver = true; showGameOver(); return; }

            // --- เริ่มโหมดเฉลย + แอนิเมชัน ---
            enableAnswerButtons(false);

            // ระบุปุ่มไหนคือคำตอบที่ถูก/ผิด
            correctBtnRef = choice1Button.getText().equals(correct) ? choice1Button : choice2Button;
            wrongBtnRef   = (correctBtnRef == choice1Button) ? choice2Button : choice1Button;

            // ไฮไลท์ (เขียว=ถูก, แดง=ผิด)
            correctBtnRef.setBorder(BorderFactory.createLineBorder(Color.GREEN, 3));
            wrongBtnRef.setBorder(BorderFactory.createLineBorder(Color.RED, 3));

            correctToReveal = correct;
            revealActive = true;
            revealStart = System.currentTimeMillis();

            // ตั้งรูป/เอฟเฟกต์สั้น ๆ
            zombieImg = zombieFrames[currentFrame]; // หรือภาพโดนยิงถ้ามี
            repaint();
        }
    }

    // --------------------------------------------
    // GAME OVER
    // --------------------------------------------

    private void showGameOver() {
        gameOver = true;
        enableAnswerButtons(false);

        if (bgMusic != null) {
            bgMusic.stop();
        }

        int finalScore = player.getScore();
        // check & save best score
        if (finalScore > Main.bestScore) {
            Main.bestScore = finalScore;
            HighScoreManager.writeBestScore(Main.bestScore);
        }

        // overlay
        gameOverPanel = new JPanel(null) {
        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (gameOverBgImg != null) {
                g.drawImage(gameOverBgImg, 0, 0, getWidth(), getHeight(), this);
            } else {
                g.setColor(new Color(0, 0, 0, 150));
                g.fillRect(0, 0, getWidth(), getHeight());
            }
        }
        };
        gameOverPanel.setBounds(0, 0, getWidth(), getHeight());


        // label
        JLabel gameOverLabel = new JLabel("GAME OVER!");
        if (customFont != null) {
            gameOverLabel.setFont(customFont.deriveFont(Font.BOLD, 34f));
        }
        gameOverLabel.setForeground(Color.WHITE);
        gameOverLabel.setBounds((getWidth() - 500) / 2, getHeight()/2 - 100, 500, 50);
        gameOverPanel.add(gameOverLabel);

        JLabel scoreLabel = new JLabel("Score: " + finalScore, SwingConstants.CENTER);
        if (customFont != null) {
            scoreLabel.setFont(customFont.deriveFont(Font.BOLD, 28f));
        }
        scoreLabel.setForeground(Color.WHITE);
        scoreLabel.setBounds((getWidth() - 500)/2, getHeight()/2 - 180, 500, 50);
        gameOverPanel.add(scoreLabel);

        // "Play Again" button
        playAgainBtn = new JButton("Play Again");
        if (customFont != null) {
            playAgainBtn.setFont(customFont.deriveFont(Font.BOLD, 10f));
        }
        playAgainBtn.setBounds(getWidth()/2 - 200, getHeight()/2, 150, 40);
        playAgainBtn.addActionListener(e -> {
            remove(gameOverPanel);
            gameOverPanel = null;
            initGame();
            repaint();
        });
        gameOverPanel.add(playAgainBtn);

        // "Back to Lobby"
        lobbyBtn = new JButton("Lobby");
        if (customFont != null) {
            lobbyBtn.setFont(customFont.deriveFont(Font.BOLD, 10f));
        }
        lobbyBtn.setBounds(getWidth()/2 + 50, getHeight()/2, 150, 40);
        lobbyBtn.addActionListener(e -> {
            // create new Lobby
            LobbyScreen newLobby = new LobbyScreen();
            newLobby.setBestScore(Main.bestScore);
            newLobby.setVisible(true);

            JFrame topFrame = (JFrame) SwingUtilities.getWindowAncestor(this);
            if (topFrame != null) {
                topFrame.dispose();
            }
        });
        gameOverPanel.add(lobbyBtn);

        add(gameOverPanel);
        setComponentZOrder(gameOverPanel, 0);
        repaint();
    }

    // --------------------------------------------
    // RENDER
    // --------------------------------------------

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);



        // background
        if (bgImg != null) {
            g.drawImage(bgImg, 0, 0, getWidth(), getHeight(), this);
        } else {
            g.setColor(Color.BLACK);
            g.fillRect(0, 0, getWidth(), getHeight());
        }

        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,       RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        // player stats
        g2.setFont(statusFont);
        g2.setColor(Color.GREEN);
        g2.drawString("Player HP: " + player.getHp(), 20, 70);

        g2.setColor(Color.YELLOW);
        g2.drawString("Score: " + player.getScore(), 20, 130);
        g2.drawString("Zombies Defeated: " + zombiesDefeated, 20, 160);

        // approach bar
        if (!gameOver) {
            float progressPercent = (float) timeCounter / zombieTimeLimit;
            int barWidth = 200;
            int barHeight = 20;

            g2.setColor(Color.DARK_GRAY);
            g2.fillRect(20, 190, barWidth, barHeight);

            g2.setColor(new Color(255, (int)(255 * (1 - progressPercent)), 0));
            g2.fillRect(20, 190, (int)(barWidth * progressPercent), barHeight);

            g2.setColor(Color.WHITE);
            g2.drawRect(20, 190, barWidth, barHeight);
            g2.drawString("Zombie Approach", 20 + barWidth + 10, 190 + 15);
        }

        // If game over
        if (gameOver) {
            g2.setColor(Color.YELLOW);
            g2.setFont(titleFont);
            String gameOverText = "GAME OVER! Final Score: " + player.getScore();
            int textWidth = g2.getFontMetrics().stringWidth(gameOverText);
            g2.drawString(gameOverText, getWidth()/2 - textWidth/2, getHeight()/2 - 50);
            g2.drawString("Zombies Defeated: " + zombiesDefeated,
                          getWidth()/2 - textWidth/2,
                          getHeight()/2);
        }
        // draw player & zombie
        // draw player & zombie
        int panelW = getWidth(), panelH = getHeight();
        int centerX = panelW / 2, centerY = panelH / 2;

        // กัน playerImg เป็น null
        Image imgPlayer = (playerImg != null) ? playerImg
            : (playerFrames[0] != null ? playerFrames[0] : shootImg);

        // ผู้เล่นอยู่ซ้ายแบบคงที่
        drawCharacter(g2, imgPlayer,
            centerX - HORIZONTAL_SEPARATION, centerY,
            PLAYER_WIDTH, PLAYER_HEIGHT);

        // ซอมบี้อยู่ขวา + สั่น
        drawCharacter(g2, zombieImg,
            centerX + currentSeparation + zombieShakeX, centerY,
            ZOMBIE_WIDTH, ZOMBIE_HEIGHT);

        // === วาด overlay เฉลย “บนสุด” หลังตัวละคร ===
        if (revealActive && correctToReveal != null) {
            long el = System.currentTimeMillis() - revealStart;
            int alpha = Math.min(200, (int)(200 * (el / (float)REVEAL_MS)));
            int boxW = 520, boxH = 80;
            int boxX = (getWidth() - boxW) / 2;
            int boxY = getHeight() - 280;

            g2.setColor(new Color(0, 0, 0, alpha));
            g2.fillRoundRect(boxX, boxY, boxW, boxH, 18, 18);
            g2.setColor(Color.WHITE);
            g2.drawRoundRect(boxX, boxY, boxW, boxH, 18, 18);

            String msg = "Correct: " + correctToReveal;
            g2.setFont(pickFontFor(msg, 36, Font.BOLD));
            int tw = g2.getFontMetrics().stringWidth(msg);
            g2.drawString(msg, boxX + (boxW - tw)/2,
                        boxY + boxH/2 + g2.getFontMetrics().getAscent()/2 - 6);
        }






    }

    private void drawCharacter(Graphics2D g2, Image img,
                               int centerX, int centerY,
                               int w, int h) {
        if (img == null) return;
        int x = centerX - w / 2;
        int y = centerY - h / 2 + 150;
        g2.drawImage(img, x, y, w, h, this);
    }
}
