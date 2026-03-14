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
    // FIELDSS
    // --------------------------------------------

    private Player player;
    private Zombie zombie;
    private boolean gameOver;
    private int timeCounter;
    private Difficulty difficulty;
    private int zombiesDefeated;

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

    private void loadCSVData() {
        vocabList = readVocabularyFromResource(CSV_RESOURCE);
        if (vocabList == null || vocabList.length == 0) {
            System.err.println("No vocab found in CSV. Using fallback data.");
            vocabList = new Vocabulary[] {
                new Vocabulary("Apple", "แอปเปิ้ล", new String[]{})
            };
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
        englishWordLabel.setForeground(Color.WHITE);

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

        playerheal = loadAndScaleImageResource("/assets/heal.png", ZOMBIE_WIDTH, ZOMBIE_HEIGHT);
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

    private void loadNewQuestion() {
        if (vocabList == null || vocabList.length == 0) {
            englishWordLabel.setText("No vocab data!");
            choice1Button.setText("(No data)");
            choice2Button.setText("(No data)");
            return;
        }

        // pick random correct
        int correctIndex = rand.nextInt(vocabList.length);
        Vocabulary correctV = vocabList[correctIndex];
        String correctWord = correctV.getCorrectTranslation();

        // pick distinct wrong
        String wrongWord = "(No data)";
        if (vocabList.length > 1) {
            int wrongIndex;
            do {
                wrongIndex = rand.nextInt(vocabList.length);
            } while (wrongIndex == correctIndex);
            wrongWord = vocabList[wrongIndex].getCorrectTranslation();
        }

        // Build the 2 answers
        answerChoices = new String[]{ correctWord, wrongWord };
        currentQuestion = new Vocabulary(correctV.getEnglishWord(), correctWord, new String[]{});

        // Shuffle
        for (int i = 0; i < answerChoices.length; i++) {
            int j = rand.nextInt(answerChoices.length);
            String tmp = answerChoices[i];
            answerChoices[i] = answerChoices[j];
            answerChoices[j] = tmp;
        }

        // Update label & button text
        englishWordLabel.setText(currentQuestion.getEnglishWord());
        choice1Button.setText(answerChoices[0]);
        choice2Button.setText(answerChoices[1]);

        // styling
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

        if (e.getSource() == choice1Button) {
            checkAnswer(answerChoices[0]);
        } else if (e.getSource() == choice2Button) {
            checkAnswer(answerChoices[1]);
        } else if (e.getSource() == restartButton) {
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
            // wrong => damage
            player.takeDamage(WRONG_ANSWER_PENALTY);
            if (!player.isAlive()) {
                gameOver = true;
                showGameOver();
                return;
            }
            timeCounter = 0;
            currentSeparation = HORIZONTAL_SEPARATION;
            loadNewQuestion();
        }
        repaint();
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
            @Override
            protected void paintComponent(Graphics g) {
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
        int panelW = getWidth();
        int panelH = getHeight();
        int centerX = panelW / 2;
        int centerY = panelH / 2;

        drawCharacter(g2, playerImg, centerX - HORIZONTAL_SEPARATION, centerY,
                      PLAYER_WIDTH, PLAYER_HEIGHT);

        drawCharacter(g2, zombieImg, centerX + currentSeparation, centerY,
                      ZOMBIE_WIDTH, ZOMBIE_HEIGHT);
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
