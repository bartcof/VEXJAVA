import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.event.ActionEvent;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.undo.UndoManager;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.Manifest;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.CancellationException;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

public class Main {
    private static final Color BG = new Color(18, 20, 28);
    private static final Color SIDEBAR = new Color(25, 28, 38);
    private static final Color PANEL = new Color(30, 33, 45);
    private static final Color PURPLE = new Color(105, 91, 235);
    private static final Color PURPLE_HOVER = new Color(130, 116, 255);
    private static final Color TEXT = new Color(239, 241, 250);
    private static final Color MUTED = new Color(157, 165, 187);
    private static final Color GREEN = new Color(91, 199, 143);
    private static final Color RED = new Color(235, 104, 112);
    private static final Color YELLOW = new Color(235, 190, 92);

    private static JFrame frame;
    private static CardLayout cardLayout;
    private static JPanel pages;

    private static File projectFolder;
    private static JTextField nameField, versionField, mainClassField;
    private static JTextField iconField, outputField, jdkField, innoField;
    private static JCheckBox separateOutputFolderCheck, installDirChooserCheck;
    private static JCheckBox shortcutPromptCheck, openOutputAfterBuildCheck;
    private static JComboBox<String> themeCombo;
    private static JComboBox<String> languageCombo;
    private static JComboBox<String> editorFontSizeCombo;
    private static JComboBox<String> targetReleaseCombo;
    private static JCheckBox editorAutoSaveCheck, editorLineNumbersCheck;
    private static JCheckBox compilerWarningsCheck, debugSymbolsCheck, copyResourcesCheck;
    private static JCheckBox parameterNamesCheck, warningsAsErrorsCheck;
    private static JLabel memoryLabel;
    private static JLabel toolStatusLabel;
    private static JProgressBar toolProgressBar;
    private static JButton findToolsButton, downloadJdkButton, downloadInnoButton, verifyToolsButton;
    private static JPanel appRoot, sidebarPanel;
    private static JLabel brandLogoLabel, brandSloganLabel;
    private static JTextPane editorPane;
    private static JTextArea editorLineNumbers;
    private static UndoManager editorUndoManager;
    private static JLabel editorFileLabel, editorStatusLabel;
    private static File openEditorFile;
    private static boolean editorDirty;
    private static javax.swing.Timer editorAutoSaveTimer;
    private static String currentLanguage = "ru";
    private static final List<String> knownProjects = new ArrayList<>();
    private static File lastInstaller;
    private static JLabel projectLabel, stageLabel, percentLabel, elapsedLabel, etaLabel;
    private static JProgressBar progressBar;
    private static JTextArea logArea;
    private static HoverButton buildButton, cancelButton;
    private static javax.swing.Timer elapsedTimer;
    private static long buildStartedAt;
    private static volatile Process activeProcess;
    private static SwingWorker<Boolean, BuildEvent> activeWorker;

    private static final Properties settings = new Properties();
    private static final List<String> history = new ArrayList<>();
    private static DefaultListModel<String> projectListModel;
    private static DefaultListModel<String> historyListModel;
    private static JTextField projectSearchField;
    private static JTextField historySearchField;
    private static final Map<String, HoverButton> navigationButtons = new LinkedHashMap<>();
    private static String activePage = "home";
    private static volatile boolean cancelRequested;
    private static final File settingsFile = new File(
            System.getProperty("user.home"), ".vexjava/settings.properties");
    private static final File legacySettingsFile = new File(
            System.getProperty("user.home"), ".vexlora/settings.properties");

    private static final int[] STAGE_PROGRESS = {5, 32, 45, 58, 93, 100};
    private static final String[] STAGES = {
            t("Поиск исходных файлов"),
            t("Компиляция Java"),
            t("Подготовка библиотек"),
            t("Создание JAR"),
            t("Создание Windows EXE"),
            t("Проверка установщика")
    };

    public static void main(String[] args) {
        if (args.length > 0 && "--self-test".equalsIgnoreCase(args[0])) {
            runSelfTests();
            return;
        }
        SwingUtilities.invokeLater(() -> {
            configureLookAndFeel();
            loadSettings();
            createWindow();
        });
    }

    private static void configureLookAndFeel() {
        try {
            for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
                if ("Nimbus".equals(info.getName())) {
                    UIManager.setLookAndFeel(info.getClassName());
                    break;
                }
            }
        } catch (Exception ignored) {
            // Custom component styling remains available with the platform L&F.
        }
        UIManager.put("defaultFont", new Font("Segoe UI", Font.PLAIN, 13));
        UIManager.put("OptionPane.messageFont", new Font("Segoe UI", Font.PLAIN, 13));
        UIManager.put("OptionPane.buttonFont", new Font("Segoe UI", Font.BOLD, 12));
        UIManager.put("ScrollBar.background", new Color(24, 27, 38));
        UIManager.put("ScrollBar.track", new Color(24, 27, 38));
        UIManager.put("ScrollBar.thumb", new Color(73, 77, 99));
        UIManager.put("ScrollBar.thumbDarkShadow", new Color(73, 77, 99));
        UIManager.put("ScrollBar.thumbHighlight", new Color(94, 98, 120));
        UIManager.put("ScrollBar.thumbShadow", new Color(73, 77, 99));
    }

    private static void createWindow() {
        frame = new JFrame("VEXJAVA — Java to Windows Builder");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setMinimumSize(new Dimension(760, 560));
        frame.setSize(1280, 840);
        frame.setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout());
        appRoot = root;
        root.setBackground(BG);

        JPanel sidebar = new JPanel();
        sidebarPanel = sidebar;
        sidebar.setBackground(SIDEBAR);
        sidebar.setPreferredSize(new Dimension(230, 0));
        sidebar.setBorder(new EmptyBorder(25, 18, 25, 18));
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));

        JLabel logo = new JLabel("VEXJAVA");
        brandLogoLabel = logo;
        logo.setForeground(TEXT);
        logo.setFont(new Font("Segoe UI", Font.BOLD, 25));
        JLabel slogan = new JLabel("BUILD WITHOUT LIMITS");
        brandSloganLabel = slogan;
        slogan.setForeground(MUTED);
        slogan.setFont(new Font("Segoe UI", Font.PLAIN, 10));

        sidebar.add(logo);
        sidebar.add(Box.createVerticalStrut(5));
        sidebar.add(slogan);
        sidebar.add(Box.createVerticalStrut(45));
        addNav(sidebar, t("Главная"), "home");
        addNav(sidebar, t("Мой проект"), "project");
        addNav(sidebar, t("Центр проектов"), "center");
        addNav(sidebar, t("Редактор"), "editor");
        addNav(sidebar, t("История сборок"), "history");
        addNav(sidebar, t("Настройки"), "settings");


        cardLayout = new CardLayout();
        pages = new JPanel(cardLayout);
        pages.setBackground(BG);
        pages.add(scrollPage(createHomePage()), "home");
        pages.add(scrollPage(createProjectPage()), "project");
        pages.add(scrollPage(createProjectCenterPage()), "center");
        pages.add(scrollPage(createEditorPage()), "editor");
        pages.add(scrollPage(createHistoryPage()), "history");
        pages.add(scrollPage(createSettingsPage()), "settings");


        root.add(createTopBar(), BorderLayout.NORTH);
        root.add(sidebar, BorderLayout.WEST);
        root.add(pages, BorderLayout.CENTER);
        frame.setContentPane(root);

        applySettings();
        frame.setVisible(true);
        applyTheme();
        setActiveNav("home");
        updateProjectList();
        refreshHistory();
        updateMemoryLabel();
        installKeyboardShortcuts();
        updateResponsiveLayout();
        frame.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                updateResponsiveLayout();
            }
        });
    }

    private static JPanel createTopBar() {
        JPanel bar = new JPanel(new BorderLayout(12, 0));
        bar.setBackground(BG);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(46, 49, 65)),
                new EmptyBorder(9, 18, 9, 18)));
        JLabel context = new JLabel(t("РАБОЧЕЕ ПРОСТРАНСТВО  /  JAVA → WINDOWS"));
        context.setForeground(MUTED);
        context.setFont(new Font("Segoe UI", Font.BOLD, 10));
        JLabel status = new JLabel("VEXJAVA  •  IDE + BUILD STUDIO");
        status.setForeground(new Color(188, 179, 255));
        status.setFont(new Font("Segoe UI", Font.BOLD, 11));

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        right.setOpaque(false);
        JLabel languageLabel = new JLabel(t("Язык"));
        languageLabel.setForeground(MUTED);
        languageCombo = new JComboBox<>(new String[]{t("Русский"), "English", "Latviešu"});
        languageCombo.setToolTipText("Русский / English / Latviešu");
        languageCombo.setPreferredSize(new Dimension(118, 30));
        languageCombo.setSelectedIndex("en".equals(currentLanguage) ? 1 : "lv".equals(currentLanguage) ? 2 : 0);
        languageCombo.addActionListener(e -> {
            int selected = languageCombo.getSelectedIndex();
            String language = selected == 1 ? "en" : selected == 2 ? "lv" : "ru";
            if (!language.equals(currentLanguage)) switchLanguage(language);
        });
        right.add(status);
        right.add(languageLabel);
        right.add(languageCombo);
        bar.add(context, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private static String t(String source) {
        return VexJavaI18n.translate(currentLanguage, source);
    }

    private static void switchLanguage(String language) {
        if (language == null || language.equals(currentLanguage)) return;
        if (nameField != null) saveSettings();
        currentLanguage = language;
        settings.setProperty("language", language);
        saveSettings();
        Rectangle bounds = frame == null ? null : frame.getBounds();
        if (frame != null) frame.dispose();
        navigationButtons.clear();
        createWindow();
        if (bounds != null && frame != null) frame.setBounds(bounds);
    }

    private static void updateResponsiveLayout() {
        if (frame == null || sidebarPanel == null) return;
        int width = frame.getWidth();
        boolean compact = width < 1040;
        sidebarPanel.setPreferredSize(new Dimension(compact ? 68 : 218, 0));
        sidebarPanel.setBorder(new EmptyBorder(25, compact ? 8 : 18, 25, compact ? 8 : 18));
        if (brandLogoLabel != null) {
            brandLogoLabel.setText(compact ? "VJ" : "VEXJAVA");
            brandLogoLabel.setFont(new Font("Segoe UI", Font.BOLD, compact ? 14 : 25));
            brandLogoLabel.setHorizontalAlignment(compact ? SwingConstants.CENTER : SwingConstants.LEFT);
            brandLogoLabel.setAlignmentX(compact ? Component.CENTER_ALIGNMENT : Component.LEFT_ALIGNMENT);
            brandLogoLabel.setMaximumSize(new Dimension(compact ? 52 : Integer.MAX_VALUE, 30));
            brandLogoLabel.setToolTipText(compact ? "VEXJAVA" : null);
        }
        if (brandSloganLabel != null) brandSloganLabel.setVisible(!compact);
        Map<String, String> compactLabels = Map.of(
                "home", "H", "project", "P", "center", "C",
                "editor", "E", "history", "B", "settings", "S");
        for (Map.Entry<String, HoverButton> entry : navigationButtons.entrySet()) {
            HoverButton button = entry.getValue();
            if (compact) {
                button.setText(compactLabels.getOrDefault(entry.getKey(), "?"));
                button.setFont(new Font("Segoe UI", Font.BOLD, 10));
                button.setHorizontalAlignment(SwingConstants.CENTER);
                button.setMargin(new Insets(4, 0, 4, 0));
                button.setBorder(new EmptyBorder(4, 0, 4, 0));
                button.setToolTipText(t(navTitle(entry.getKey())));
                button.setMaximumSize(new Dimension(48, 42));
                button.setPreferredSize(new Dimension(48, 42));
            } else {
                button.setText(t(navTitle(entry.getKey())));
                button.setFont(new Font("Segoe UI", Font.BOLD, 13));
                button.setHorizontalAlignment(SwingConstants.LEFT);
                button.setBorder(new EmptyBorder(10, 18, 10, 18));
                button.setMargin(new Insets(8, 12, 8, 12));
                button.setToolTipText(t("Открыть раздел: ") + t(navTitle(entry.getKey())));
                button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
                button.setPreferredSize(new Dimension(180, 42));
            }
        }
        sidebarPanel.revalidate();
        if (appRoot != null) appRoot.revalidate();
        frame.getContentPane().revalidate();
    }

    private static String navTitle(String page) {
        return switch (page) {
            case "home" -> t("Главная");
            case "project" -> t("Мой проект");
            case "center" -> t("Центр проектов");
            case "editor" -> t("Редактор");
            case "history" -> t("История сборок");
            default -> t("Настройки");
        };
    }

    private static void installKeyboardShortcuts() {
        JRootPane pane = frame.getRootPane();
        pane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke("control O"), "chooseProject");
        pane.getActionMap().put("chooseProject", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { chooseProject(); }
        });
        pane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke("F5"), "checkProject");
        pane.getActionMap().put("checkProject", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { checkProject(); }
        });
        pane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke("control B"), "startBuild");
        pane.getActionMap().put("startBuild", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { startBuild(); }
        });
        pane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke("control S"), "saveEditor");
        pane.getActionMap().put("saveEditor", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { saveEditorFile(); }
        });
        pane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke("control shift F"), "findEditor");
        pane.getActionMap().put("findEditor", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { findInEditor(); }
        });
    }

    private static void setActiveNav(String page) {
        activePage = page;
        for (Map.Entry<String, HoverButton> entry : navigationButtons.entrySet()) {
            boolean selected = entry.getKey().equals(page);
            HoverButton button = entry.getValue();
            button.setHoverColors(selected ? new Color(68, 61, 122) : SIDEBAR,
                    selected ? new Color(79, 70, 145) : new Color(39, 43, 58));
            button.setForeground(selected ? Color.WHITE : MUTED);
        }
    }

    private static void addNav(JPanel parent, String title, String page) {
        HoverButton b = makeButton(title, SIDEBAR, new Color(39, 43, 58));
        b.setHorizontalAlignment(SwingConstants.LEFT);
        b.setMaximumSize(new Dimension(190, 42));
        b.setToolTipText("Открыть раздел: " + title);
        navigationButtons.put(page, b);
        b.addActionListener(e -> {
            cardLayout.show(pages, page);
            setActiveNav(page);
            if ("history".equals(page)) refreshHistory();
            if ("center".equals(page)) updateProjectList();
            if ("editor".equals(page)) refreshEditorTree();
        });
        parent.add(b);
        parent.add(Box.createVerticalStrut(7));
    }
    private static JScrollPane scrollPage(JPanel page) {
        JScrollPane scroll = new JScrollPane(
                page,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER
        );

        scroll.setBorder(null);
        scroll.getViewport().setBackground(BG);
        scroll.getVerticalScrollBar().setUnitIncrement(22);

        return scroll;
    }

    private static class ScrollablePage extends JPanel implements Scrollable {
        private static final long serialVersionUID = 1L;

        ScrollablePage() {
            setBackground(BG);
            setBorder(new EmptyBorder(25, 30, 25, 30));
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(
                Rectangle visibleRect, int orientation, int direction) {
            return 22;
        }

        @Override
        public int getScrollableBlockIncrement(
                Rectangle visibleRect, int orientation, int direction) {
            return Math.max(22, visibleRect.height - 22);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
    private static JPanel pagePanel() {
        JPanel p = new ScrollablePage();
        return p;
    }

    private static void heading(JPanel p, String title, String subtitle) {
        JLabel h = new JLabel(title);
        h.setForeground(TEXT);
        h.setFont(new Font("Segoe UI", Font.BOLD, 27));
        h.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel s = new JLabel(subtitle);
        s.setForeground(MUTED);
        s.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        s.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(h);
        p.add(Box.createVerticalStrut(8));
        p.add(s);
        p.add(Box.createVerticalStrut(24));
    }

    private static JPanel createHomePage() {
        JPanel p = pagePanel();
        heading(p, t("Добро пожаловать в VEXJAVA"),
                t("Понятная сборка Java-проекта в готовый Windows-установщик."));

        JPanel hero = new JPanel(new BorderLayout(18, 8));
        hero.setBackground(PANEL);
        hero.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(59, 54, 91)),
                new EmptyBorder(22, 23, 22, 23)));
        hero.setMaximumSize(new Dimension(Integer.MAX_VALUE, 190));
        hero.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel heroText = new JPanel();
        heroText.setOpaque(false);
        heroText.setLayout(new BoxLayout(heroText, BoxLayout.Y_AXIS));
        JLabel eyebrow = new JLabel("BUILD STUDIO  •  JAVA TO WINDOWS");
        eyebrow.setForeground(new Color(176, 164, 255));
        eyebrow.setFont(new Font("Segoe UI", Font.BOLD, 10));
        JLabel title = new JLabel(t("Твой проект. Готовый установщик."));
        title.setForeground(TEXT);
        title.setFont(new Font("Segoe UI", Font.BOLD, 23));
        JLabel description = new JLabel(t("Выбери папку проекта, проверь окружение и запусти сборку."));
        description.setForeground(MUTED);
        description.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        heroText.add(eyebrow);
        heroText.add(Box.createVerticalStrut(10));
        heroText.add(title);
        heroText.add(Box.createVerticalStrut(8));
        heroText.add(description);
        heroText.add(Box.createVerticalStrut(15));

        JButton choose = actionButton(t("＋  Выбрать Java-проект"));
        choose.setMaximumSize(new Dimension(245, 42));
        choose.addActionListener(e -> chooseProject());
        heroText.add(choose);

        JPanel quick = new JPanel();
        quick.setOpaque(false);
        quick.setLayout(new BoxLayout(quick, BoxLayout.Y_AXIS));
        JButton check = actionButton(t("Проверить проект"));
        check.addActionListener(e -> checkProject());
        HoverButton configure = actionButton(t("Настроить сборку"));
        configure.setBackground(new Color(54, 59, 79));
        configure.setHoverColors(new Color(54, 59, 79), new Color(70, 76, 100));
        configure.addActionListener(e -> {
            cardLayout.show(pages, "project");
            setActiveNav("project");
        });
        quick.add(check);
        quick.add(Box.createVerticalStrut(9));
        quick.add(configure);
        hero.add(heroText, BorderLayout.CENTER);
        hero.add(quick, BorderLayout.EAST);
        p.add(hero);
        p.add(Box.createVerticalStrut(16));

        JLabel statusTitle = sectionLabel(t("СОСТОЯНИЕ ПРОЕКТА"));
        p.add(statusTitle);
        p.add(Box.createVerticalStrut(8));
        projectLabel = new JLabel(t("Проект не выбран — начни с выбора папки."));
        projectLabel.setForeground(MUTED);
        projectLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        projectLabel.setBorder(new EmptyBorder(11, 13, 11, 13));
        projectLabel.setBackground(new Color(25, 28, 40));
        projectLabel.setOpaque(true);
        projectLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        projectLabel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        p.add(projectLabel);
        p.add(Box.createVerticalStrut(9));
        memoryLabel = new JLabel(t("Память VEXJAVA: измерение..."));
        memoryLabel.setForeground(MUTED);
        memoryLabel.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        memoryLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(memoryLabel);
        p.add(Box.createVerticalStrut(17));

        JPanel tips = createCardPanel();
        tips.setLayout(new BoxLayout(tips, BoxLayout.Y_AXIS));
        tips.setMaximumSize(new Dimension(Integer.MAX_VALUE, 116));
        JLabel tipsTitle = new JLabel(t("Как получить установщик"));
        tipsTitle.setForeground(TEXT);
        tipsTitle.setFont(new Font("Segoe UI", Font.BOLD, 14));
        JLabel tipsText = new JLabel(t("1. Выбери папку с исходниками  •  2. Проверь JDK и Inno Setup  •  3. Нажми «Собрать Windows EXE»."));
        tipsText.setForeground(MUTED);
        tipsText.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        JLabel shortcutText = new JLabel(t("Горячие клавиши: Ctrl+O — проект, F5 — проверка, Ctrl+B — сборка."));
        shortcutText.setForeground(new Color(176, 164, 255));
        shortcutText.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        tips.add(tipsTitle);
        tips.add(Box.createVerticalStrut(9));
        tips.add(tipsText);
        tips.add(Box.createVerticalStrut(7));
        tips.add(shortcutText);
        p.add(tips);
        return p;
    }

    private static JLabel sectionLabel(String text) {
        JLabel label = new JLabel(text);
        label.setForeground(MUTED);
        label.setFont(new Font("Segoe UI", Font.BOLD, 10));
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private static JPanel createCardPanel() {
        JPanel panel = new JPanel();
        panel.setBackground(PANEL);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(47, 51, 68)),
                new EmptyBorder(15, 16, 15, 16)));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        return panel;
    }

    private static JPanel createProjectPage() {
        JPanel p = pagePanel();
        heading(p, t("Мой проект"), t("Настройте приложение и параметры будущего Windows-установщика."));

        JPanel details = createCardPanel();
        details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS));
        details.setMaximumSize(new Dimension(Integer.MAX_VALUE, 430));
        details.add(sectionLabel(t("ОСНОВНЫЕ ДАННЫЕ")));
        details.add(Box.createVerticalStrut(12));
        nameField = addField(details, t("Название приложения"));
        versionField = addField(details, t("Версия · например 1.0.0"));
        mainClassField = addField(details, t("Главный класс · например com.example.Main"));
        iconField = addField(details, t("Файл иконки приложения (.ico)"));
        outputField = addField(details, t("Папка для готового установщика"));

        JButton icon = actionButton(t("Выбрать ICO"));
        icon.addActionListener(e -> chooseFile(iconField, "ICO", "ico"));
        JButton output = actionButton(t("Выбрать папку результата"));
        output.addActionListener(e -> chooseDirectory(outputField));
        JPanel browseRow = new JPanel(new GridLayout(1, 2, 10, 0));
        browseRow.setOpaque(false);
        browseRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        browseRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        browseRow.add(icon);
        browseRow.add(output);
        details.add(browseRow);

        JPanel options = createCardPanel();
        options.setLayout(new BoxLayout(options, BoxLayout.Y_AXIS));
        options.setMaximumSize(new Dimension(Integer.MAX_VALUE, 220));
        options.add(sectionLabel(t("ПОВЕДЕНИЕ УСТАНОВЩИКА")));
        options.add(Box.createVerticalStrut(10));
        separateOutputFolderCheck = makeCheckBox(t("Создавать отдельную папку для каждой сборки"));
        installDirChooserCheck = makeCheckBox(t("Разрешить выбрать папку установки в мастере"));
        shortcutPromptCheck = makeCheckBox(t("Предложить создать ярлык на рабочем столе"));
        openOutputAfterBuildCheck = makeCheckBox(t("Открывать папку результата после сборки"));
        separateOutputFolderCheck.setSelected(true);
        installDirChooserCheck.setSelected(true);
        shortcutPromptCheck.setSelected(true);
        openOutputAfterBuildCheck.setSelected(true);
        options.add(separateOutputFolderCheck);
        options.add(Box.createVerticalStrut(8));
        options.add(installDirChooserCheck);
        options.add(Box.createVerticalStrut(8));
        options.add(shortcutPromptCheck);
        options.add(Box.createVerticalStrut(8));
        options.add(openOutputAfterBuildCheck);

        JPanel compilerOptions = createCardPanel();
        compilerOptions.setLayout(new BoxLayout(compilerOptions, BoxLayout.Y_AXIS));
        compilerOptions.setMaximumSize(new Dimension(Integer.MAX_VALUE, 240));
        compilerOptions.add(sectionLabel(t("НАСТРОЙКИ КОМПИЛЯТОРА")));
        compilerOptions.add(Box.createVerticalStrut(9));
        compilerWarningsCheck = makeCheckBox(t("Включить расширенные предупреждения javac (-Xlint:all)"));
        debugSymbolsCheck = makeCheckBox(t("Добавлять отладочную информацию (-g)"));
        copyResourcesCheck = makeCheckBox(t("Копировать ресурсы из src (FXML, CSS, PNG, properties и т. д.)"));
        compilerWarningsCheck.setSelected(Boolean.parseBoolean(settings.getProperty("compilerWarnings", "true")));
        debugSymbolsCheck.setSelected(Boolean.parseBoolean(settings.getProperty("debugSymbols", "true")));
        copyResourcesCheck.setSelected(Boolean.parseBoolean(settings.getProperty("copyResources", "true")));
        parameterNamesCheck = makeCheckBox(t("Сохранять имена параметров (-parameters)"));
        warningsAsErrorsCheck = makeCheckBox(t("Считать предупреждения ошибками (-Werror)"));
        parameterNamesCheck.setSelected(Boolean.parseBoolean(settings.getProperty("parameterNames", "false")));
        warningsAsErrorsCheck.setSelected(Boolean.parseBoolean(settings.getProperty("warningsAsErrors", "false")));
        compilerOptions.add(compilerWarningsCheck);
        compilerOptions.add(Box.createVerticalStrut(6));
        compilerOptions.add(debugSymbolsCheck);
        compilerOptions.add(Box.createVerticalStrut(6));
        compilerOptions.add(copyResourcesCheck);
        compilerOptions.add(Box.createVerticalStrut(6));
        compilerOptions.add(parameterNamesCheck);
        compilerOptions.add(Box.createVerticalStrut(6));
        compilerOptions.add(warningsAsErrorsCheck);

        // Keep the stored value canonical and independent of the currently selected UI language.
        targetReleaseCombo = new JComboBox<>(new String[]{"Auto", "17", "21", "25"});
        String savedRelease = settings.getProperty("targetRelease", "Auto");
        if (savedRelease.equalsIgnoreCase("Авто")) savedRelease = "Auto";
        targetReleaseCombo.setSelectedItem(savedRelease);
        targetReleaseCombo.setMaximumSize(new Dimension(180, 34));
        targetReleaseCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel targetReleaseLabel = new JLabel(t("Целевая версия Java (--release)"));
        targetReleaseLabel.setForeground(MUTED);
        targetReleaseLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        compilerOptions.add(Box.createVerticalStrut(8));
        compilerOptions.add(targetReleaseLabel);
        compilerOptions.add(Box.createVerticalStrut(5));
        compilerOptions.add(targetReleaseCombo);

        JButton save = actionButton(t("Сохранить параметры"));
        save.addActionListener(e -> saveSettings());
        JButton openResult = actionButton(t("Открыть папку результата"));
        openResult.addActionListener(e -> openOutputDirectory());
        buildButton = actionButton(t("СОБРАТЬ WINDOWS EXE"));
        buildButton.setBackground(new Color(42, 145, 105));
        buildButton.setHoverColors(new Color(42, 145, 105), new Color(55, 169, 123));
        buildButton.addActionListener(e -> startBuild());
        cancelButton = actionButton(t("Остановить сборку"));
        cancelButton.setBackground(new Color(130, 55, 65));
        cancelButton.setHoverColors(new Color(130, 55, 65), new Color(165, 68, 80));
        cancelButton.setEnabled(false);
        cancelButton.addActionListener(e -> cancelBuild());

        JPanel actions = new JPanel(new GridLayout(2, 2, 10, 10));
        actions.setOpaque(false);
        actions.setAlignmentX(Component.LEFT_ALIGNMENT);
        actions.setMaximumSize(new Dimension(Integer.MAX_VALUE, 100));
        actions.add(save);
        actions.add(openResult);
        actions.add(buildButton);
        actions.add(cancelButton);

        JLabel hint = new JLabel(t("Подсказка: сначала нажмите «Проверить проект» на главной странице."));
        hint.setForeground(MUTED);
        hint.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);

        p.add(details);
        p.add(Box.createVerticalStrut(14));
        p.add(options);
        p.add(Box.createVerticalStrut(14));
        p.add(compilerOptions);
        p.add(Box.createVerticalStrut(14));
        p.add(actions);
        p.add(Box.createVerticalStrut(9));
        p.add(hint);
        return p;
    }

    private static JPanel createSettingsPage() {
        JPanel p = pagePanel();
        heading(p, t("Настройки VEXJAVA"), t("Пути к инструментам, оформление и профили сборки."));

        JPanel tools = createCardPanel();
        tools.setLayout(new BoxLayout(tools, BoxLayout.Y_AXIS));
        tools.setMaximumSize(new Dimension(Integer.MAX_VALUE, 360));
        tools.add(sectionLabel(t("ИНСТРУМЕНТЫ СБОРКИ")));
        tools.add(Box.createVerticalStrut(10));
        jdkField = addField(tools, t("Папка JDK · должна содержать bin/jpackage.exe"));
        innoField = addField(tools, t("Путь к Inno Setup Compiler · ISCC.exe"));

        JButton chooseJdk = actionButton(t("Выбрать папку JDK"));
        chooseJdk.addActionListener(e -> chooseDirectory(jdkField));
        JButton chooseInno = actionButton(t("Выбрать ISCC.exe"));
        chooseInno.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle(t("Выбрать Inno Setup Compiler"));
            chooser.setSelectedFile(new File("ISCC.exe"));
            if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
                innoField.setText(chooser.getSelectedFile().getAbsolutePath());
            }
        });
        JPanel manualRow = new JPanel(new GridLayout(1, 2, 8, 0));
        manualRow.setOpaque(false);
        manualRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        manualRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        manualRow.add(chooseJdk); manualRow.add(chooseInno);
        tools.add(manualRow);
        tools.add(Box.createVerticalStrut(10));

        findToolsButton = actionButton(t("Найти автоматически"));
        findToolsButton.addActionListener(e -> autoFindTools(true));
        verifyToolsButton = actionButton(t("Проверить инструменты"));
        verifyToolsButton.addActionListener(e -> verifyTools());
        downloadJdkButton = actionButton(t("Скачать актуальную JDK LTS"));
        downloadJdkButton.addActionListener(e -> startToolDownload("jdk"));
        downloadInnoButton = actionButton(t("Скачать Inno Setup"));
        downloadInnoButton.addActionListener(e -> startToolDownload("inno"));
        JPanel managerRow1 = new JPanel(new GridLayout(1, 2, 8, 0));
        managerRow1.setOpaque(false); managerRow1.setAlignmentX(Component.LEFT_ALIGNMENT);
        managerRow1.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        managerRow1.add(findToolsButton); managerRow1.add(verifyToolsButton);
        JPanel managerRow2 = new JPanel(new GridLayout(1, 2, 8, 0));
        managerRow2.setOpaque(false); managerRow2.setAlignmentX(Component.LEFT_ALIGNMENT);
        managerRow2.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        managerRow2.add(downloadJdkButton); managerRow2.add(downloadInnoButton);
        tools.add(managerRow1);
        tools.add(Box.createVerticalStrut(8));
        tools.add(managerRow2);
        tools.add(Box.createVerticalStrut(10));
        toolProgressBar = new JProgressBar(0, 100);
        toolProgressBar.setStringPainted(true);
        toolProgressBar.setValue(0);
        toolProgressBar.setAlignmentX(Component.LEFT_ALIGNMENT);
        toolProgressBar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 18));
        toolStatusLabel = new JLabel(t("Инструменты будут проверены автоматически; загрузка доступна по кнопке."));
        toolStatusLabel.setForeground(MUTED);
        toolStatusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        toolStatusLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        tools.add(toolProgressBar);
        tools.add(Box.createVerticalStrut(6));
        tools.add(toolStatusLabel);
        JLabel securityHint = new JLabel(t("JDK проверяется по SHA-256; установщик Inno Setup — по цифровой подписи. Запуск установщика только после подтверждения."));
        securityHint.setForeground(MUTED);
        securityHint.setFont(new Font("Segoe UI", Font.PLAIN, 10));
        securityHint.setAlignmentX(Component.LEFT_ALIGNMENT);
        tools.add(Box.createVerticalStrut(5));
        tools.add(securityHint);

        JPanel appearance = createCardPanel();
        appearance.setLayout(new BoxLayout(appearance, BoxLayout.Y_AXIS));
        appearance.setMaximumSize(new Dimension(Integer.MAX_VALUE, 260));
        appearance.add(sectionLabel(t("ВНЕШНИЙ ВИД")));
        appearance.add(Box.createVerticalStrut(10));
        JLabel themeLabel = new JLabel(t("Цветовая тема интерфейса"));
        themeLabel.setForeground(MUTED);
        themeCombo = new JComboBox<>(new String[]{"Violet", "Graphite", "Blue", "Emerald"});
        themeCombo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        themeCombo.setSelectedItem(settings.getProperty("theme", "Violet"));
        themeCombo.addActionListener(e -> applyTheme());
        themeCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        themeLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        appearance.add(themeLabel);
        appearance.add(Box.createVerticalStrut(6));
        appearance.add(themeCombo);
        appearance.add(Box.createVerticalStrut(12));
        JLabel fontLabel = new JLabel(t("Размер шрифта редактора"));
        fontLabel.setForeground(MUTED);
        fontLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        editorFontSizeCombo = new JComboBox<>(new String[]{"11", "12", "13", "14", "16", "18"});
        editorFontSizeCombo.setSelectedItem(settings.getProperty("editorFontSize", "14"));
        editorFontSizeCombo.addActionListener(e -> applyEditorPreferences());
        editorFontSizeCombo.setMaximumSize(new Dimension(160, 34));
        editorFontSizeCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        appearance.add(fontLabel); appearance.add(Box.createVerticalStrut(5)); appearance.add(editorFontSizeCombo);
        editorAutoSaveCheck = makeCheckBox(t("Автосохранение открытого файла каждые 45 секунд"));
        editorLineNumbersCheck = makeCheckBox(t("Показывать номера строк в редакторе"));
        editorAutoSaveCheck.setSelected(Boolean.parseBoolean(settings.getProperty("editorAutoSave", "true")));
        editorLineNumbersCheck.setSelected(Boolean.parseBoolean(settings.getProperty("editorLineNumbers", "true")));
        appearance.add(Box.createVerticalStrut(8)); appearance.add(editorAutoSaveCheck);
        appearance.add(Box.createVerticalStrut(6)); appearance.add(editorLineNumbersCheck);

        JPanel actions = new JPanel(new GridLayout(2, 2, 10, 10));
        actions.setOpaque(false);
        actions.setAlignmentX(Component.LEFT_ALIGNMENT);
        actions.setMaximumSize(new Dimension(Integer.MAX_VALUE, 100));
        JButton saveProfile = actionButton(t("Сохранить профиль"));
        saveProfile.addActionListener(e -> saveBuildProfile());
        JButton loadProfile = actionButton(t("Загрузить профиль"));
        loadProfile.addActionListener(e -> loadBuildProfile());
        JButton backup = actionButton(t("Резервная копия"));
        backup.addActionListener(e -> backupSettings());
        JButton save = actionButton(t("Сохранить и применить"));
        save.addActionListener(e -> { saveSettings(); applyTheme(); applyEditorPreferences(); });
        actions.add(saveProfile); actions.add(loadProfile); actions.add(backup); actions.add(save);

        p.add(tools); p.add(Box.createVerticalStrut(14));
        p.add(appearance); p.add(Box.createVerticalStrut(14));
        p.add(actions);
        SwingUtilities.invokeLater(() -> autoFindTools(false));
        return p;
    }

    private static JPanel createProjectCenterPage() {
        JPanel p = pagePanel();
        heading(p, t("Центр проектов"), t("Все добавленные проекты в одном месте."));

        projectSearchField = addField(p, t("Поиск по названию или пути проекта"));
        projectSearchField.setToolTipText("Введите часть имени проекта или пути");
        projectListModel = new DefaultListModel<>();
        JList<String> list = new JList<>(projectListModel);
        list.setBackground(PANEL);
        list.setForeground(TEXT);
        list.setSelectionBackground(PURPLE);
        list.setSelectionForeground(Color.WHITE);
        list.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        list.setFixedCellHeight(34);
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> l, Object value,
                                                                    int index, boolean selected, boolean focus) {
                JLabel label = (JLabel) super.getListCellRendererComponent(l, value, index, selected, focus);
                label.setBorder(new EmptyBorder(7, 11, 7, 11));
                label.setToolTipText(String.valueOf(value));
                return label;
            }
        });
        JScrollPane scroll = new JScrollPane(list);
        styleScroll(scroll);
        scroll.setPreferredSize(new Dimension(700, 300));
        scroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 300));
        scroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(scroll);
        p.add(Box.createVerticalStrut(12));

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.setOpaque(false);
        actions.setAlignmentX(Component.LEFT_ALIGNMENT);
        JButton add = actionButton(t("Добавить проект"));
        add.addActionListener(e -> {
            File selectedFolder = chooseFolderDialog(new File(System.getProperty("user.home")));
            if (selectedFolder != null) {
                String value = selectedFolder.getAbsolutePath();
                if (!knownProjects.contains(value)) knownProjects.add(value);
                updateProjectList();
                saveSettings();
            }
        });
        JButton open = actionButton(t("Открыть выбранный"));
        open.addActionListener(e -> openSelectedProject(list));
        HoverButton remove = actionButton(t("Удалить из списка"));
        remove.setBackground(new Color(91, 52, 65));
        remove.setHoverColors(new Color(91, 52, 65), new Color(120, 62, 78));
        remove.addActionListener(e -> {
            String value = list.getSelectedValue();
            if (value == null) { showError(t("Сначала выбери проект из списка.")); return; }
            knownProjects.remove(value);
            updateProjectList();
            saveSettings();
        });
        actions.add(add); actions.add(open); actions.add(remove);
        p.add(actions);

        if (projectSearchField != null) {
            projectSearchField.getDocument().addDocumentListener(new DocumentListener() {
                public void insertUpdate(DocumentEvent e) { updateProjectList(); }
                public void removeUpdate(DocumentEvent e) { updateProjectList(); }
                public void changedUpdate(DocumentEvent e) { updateProjectList(); }
            });
        }
        list.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) openSelectedProject(list);
            }
        });
        return p;
    }

    private static void openSelectedProject(JList<String> list) {
        String value = list.getSelectedValue();
        if (value == null) { showError(t("Выбери проект из списка.")); return; }
        File folder = new File(value);
        if (!folder.isDirectory()) { showError(t("Папка проекта больше не существует.")); return; }
        if (editorDirty && !saveEditorFileWithPrompt()) return;
        projectFolder = folder;
        if (projectLabel != null) projectLabel.setText("Выбран проект: " + folder.getAbsolutePath());
        if (nameField != null) nameField.setText(folder.getName());
        String main = detectMainClass(new File(folder, "src"));
        if (!main.isBlank() && mainClassField != null) mainClassField.setText(main);
        cardLayout.show(pages, "project");
        setActiveNav("project");
        refreshEditorTree();
        saveSettings();
    }

    private static void updateProjectList() {
        if (projectListModel == null) return;
        String filter = projectSearchField == null ? "" : projectSearchField.getText().trim().toLowerCase(Locale.ROOT);
        projectListModel.clear();
        for (String project : knownProjects) {
            if (filter.isEmpty() || project.toLowerCase(Locale.ROOT).contains(filter)) {
                projectListModel.addElement(project);
            }
        }
    }

    private static JPanel createEditorPage() {
        JPanel p = pagePanel();
        heading(p, t("Редактор Java"), t("Открывай исходники проекта, редактируй, ищи и сохраняй изменения прямо в VEXJAVA."));

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0));
        toolbar.setOpaque(false); toolbar.setAlignmentX(Component.LEFT_ALIGNMENT);
        JButton refresh = actionButton(t("Обновить дерево"));
        refresh.addActionListener(e -> refreshEditorTree());
        JButton open = actionButton(t("Открыть файл"));
        open.addActionListener(e -> chooseEditorFile());
        JButton save = actionButton(t("Сохранить файл"));
        save.addActionListener(e -> saveEditorFile());
        JButton find = actionButton(t("Найти в файле"));
        find.addActionListener(e -> findInEditor());
        JButton undo = actionButton(t("Отменить"));
        undo.addActionListener(e -> undoEditor());
        JButton redo = actionButton(t("Повторить"));
        redo.addActionListener(e -> redoEditor());
        JButton tabs = actionButton(t("Табуляция → 4 пробела"));
        tabs.addActionListener(e -> convertLeadingTabs());
        toolbar.add(refresh); toolbar.add(open); toolbar.add(save); toolbar.add(find);
        toolbar.add(undo); toolbar.add(redo); toolbar.add(tabs);

        DefaultMutableTreeNode root = new DefaultMutableTreeNode(projectFolder == null
                ? t("Проект не выбран") : projectFolder);
        JTree tree = new JTree(root);
        tree.setBackground(SIDEBAR); tree.setForeground(TEXT);
        tree.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        tree.setRowHeight(23);
        tree.setCellRenderer(new DefaultTreeCellRenderer() {
            @Override public Component getTreeCellRendererComponent(JTree t, Object value,
                                                                    boolean selected, boolean expanded, boolean leaf, int row, boolean focus) {
                JLabel label = (JLabel) super.getTreeCellRendererComponent(t, value, selected,
                        expanded, leaf, row, focus);
                Object nodeValue = ((DefaultMutableTreeNode) value).getUserObject();
                if (nodeValue instanceof File f) label.setText(f.getName().isBlank() ? f.getPath() : f.getName());
                return label;
            }
        });
        tree.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    var path = tree.getPathForLocation(e.getX(), e.getY());
                    if (path == null) return;
                    Object node = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
                    if (node instanceof File f && f.isFile()) openEditorFile(f);
                }
            }
        });
        JScrollPane treeScroll = new JScrollPane(tree);
        treeScroll.setPreferredSize(new Dimension(235, 460));
        treeScroll.getViewport().setBackground(SIDEBAR);
        treeScroll.setBorder(BorderFactory.createLineBorder(new Color(48, 52, 69)));

        editorPane = new JTextPane();
        editorUndoManager = new UndoManager();
        editorPane.getDocument().addUndoableEditListener(editorUndoManager);
        // Bind undo/redo on the editor itself; WHEN_FOCUSED on the root pane
        // never fires while the text component owns focus.
        editorPane.getInputMap().put(KeyStroke.getKeyStroke("control Z"), "editorUndo");
        editorPane.getActionMap().put("editorUndo", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { undoEditor(); }
        });
        editorPane.getInputMap().put(KeyStroke.getKeyStroke("control Y"), "editorRedo");
        editorPane.getActionMap().put("editorRedo", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { redoEditor(); }
        });
        editorPane.setBackground(new Color(17, 19, 27));
        editorPane.setForeground(TEXT);
        editorPane.setCaretColor(Color.WHITE);
        editorPane.setFont(new Font(Font.MONOSPACED, Font.PLAIN, editorFontSize()));
        editorPane.setMargin(new Insets(12, 12, 12, 12));
        editorLineNumbers = new JTextArea("1");
        editorLineNumbers.setEditable(false);
        editorLineNumbers.setFocusable(false);
        editorLineNumbers.setBackground(new Color(23, 25, 34));
        editorLineNumbers.setForeground(new Color(111, 119, 142));
        editorLineNumbers.setFont(new Font(Font.MONOSPACED, Font.PLAIN, editorFontSize()));
        editorLineNumbers.setBorder(new EmptyBorder(12, 8, 12, 8));
        JScrollPane editorScroll = new JScrollPane(editorPane);
        editorScroll.setBorder(BorderFactory.createLineBorder(new Color(48, 52, 69)));
        editorScroll.setRowHeaderView(editorLineNumbers);
        editorFileLabel = new JLabel(t("Файл не открыт"));
        editorFileLabel.setForeground(new Color(190, 180, 255));
        editorStatusLabel = new JLabel(t("Готово"));
        editorStatusLabel.setForeground(MUTED);
        JPanel editorHeader = new JPanel(new BorderLayout());
        editorHeader.setOpaque(false);
        editorHeader.setBorder(new EmptyBorder(5, 3, 5, 3));
        editorHeader.add(editorFileLabel, BorderLayout.WEST);
        editorHeader.add(editorStatusLabel, BorderLayout.EAST);
        JPanel editorArea = new JPanel(new BorderLayout(0, 6));
        editorArea.setOpaque(false);
        editorArea.add(editorHeader, BorderLayout.NORTH);
        editorArea.add(editorScroll, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, treeScroll, editorArea);
        split.setResizeWeight(0.23);
        split.setContinuousLayout(true);
        split.setBorder(null);
        split.setPreferredSize(new Dimension(620, 520));
        split.setMaximumSize(new Dimension(Integer.MAX_VALUE, 620));
        split.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(toolbar); p.add(Box.createVerticalStrut(10)); p.add(split);

        editorPane.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { editorChanged(); }
            @Override public void removeUpdate(DocumentEvent e) { editorChanged(); }
            @Override public void changedUpdate(DocumentEvent e) { }
        });
        refreshEditorTree();
        startEditorAutoSaveTimer();
        return p;
    }

    private static DefaultMutableTreeNode buildProjectTree(File folder, int depth, int[] count) {
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(folder);
        if (depth >= 5 || count[0] > 1800 || !folder.isDirectory()) return node;
        File[] children = folder.listFiles(file -> {
            String name = file.getName().toLowerCase(Locale.ROOT);
            if (file.isDirectory()) return !Set.of(".git", ".idea", ".gradle", ".vscode", "build", "target", "out", "node_modules").contains(name);
            return name.endsWith(".java") || name.endsWith(".xml") || name.endsWith(".properties")
                    || name.endsWith(".json") || name.endsWith(".yml") || name.endsWith(".yaml")
                    || name.endsWith(".md") || name.endsWith(".css") || name.endsWith(".fxml")
                    || name.endsWith(".txt") || name.endsWith(".gradle") || name.endsWith(".kts");
        });
        if (children == null) return node;
        Arrays.sort(children, Comparator.comparing((File f) -> !f.isDirectory())
                .thenComparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        for (File child : children) {
            if (++count[0] > 1800) break;
            node.add(buildProjectTree(child, depth + 1, count));
        }
        return node;
    }

    private static void refreshEditorTree() {
        if (editorPane == null) return;
        // The editor tree is owned by the Editor card; locate the first JTree and replace its model.
        JTree tree = findTree(pages);
        if (tree == null) return;
        DefaultMutableTreeNode root = projectFolder == null
                ? new DefaultMutableTreeNode(t("Проект не выбран"))
                : buildProjectTree(projectFolder, 0, new int[]{0});
        tree.setModel(new DefaultTreeModel(root));
        for (int i = 0; i < Math.min(3, tree.getRowCount()); i++) tree.expandRow(i);
    }

    private static JTree findTree(Component component) {
        if (component instanceof JTree tree) return tree;
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                JTree found = findTree(child);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void chooseEditorFile() {
        if (projectFolder == null) { showError(t("Сначала открой Java-проект.")); return; }
        JFileChooser chooser = new JFileChooser(projectFolder);
        chooser.setFileFilter(new FileNameExtensionFilter("Java / text source", "java", "xml", "properties", "md", "txt", "fxml", "css", "json", "yml", "yaml"));
        if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) openEditorFile(chooser.getSelectedFile());
    }

    private static void openEditorFile(File file) {
        try {
            if (projectFolder == null) throw new IOException(t("Сначала открой Java-проект."));
            Path root = projectFolder.toPath().toRealPath();
            Path target = file.toPath().toRealPath();
            if (!target.startsWith(root)) throw new SecurityException(t("Нельзя открывать файлы за пределами проекта."));
            if (!Files.isRegularFile(target) || Files.size(target) > 2_000_000) throw new IOException(t("Файл отсутствует или превышает лимит редактора 2 МБ."));
            if (editorDirty && !saveEditorFileWithPrompt()) return;
            String content = Files.readString(target, java.nio.charset.StandardCharsets.UTF_8);
            openEditorFile = target.toFile();
            editorPane.setText(content);
            editorPane.setCaretPosition(0);
            if (editorUndoManager != null) editorUndoManager.discardAllEdits();
            editorDirty = false;
            editorFileLabel.setText(openEditorFile.getName());
            editorFileLabel.setToolTipText(openEditorFile.getAbsolutePath());
            editorStatusLabel.setText(t("Файл открыт · UTF-8"));
            refreshEditorLineNumbers();
            applyEditorPreferences();
            highlightJava();
        } catch (Exception ex) { showError(t("Не удалось открыть файл: ") + ex.getMessage()); }
    }

    private static void editorChanged() {
        if (openEditorFile == null) return;
        editorDirty = true;
        if (editorFileLabel != null) editorFileLabel.setText("● " + openEditorFile.getName());
        if (editorStatusLabel != null) editorStatusLabel.setText(t("Есть несохранённые изменения"));
        refreshEditorLineNumbers();
        SwingUtilities.invokeLater(Main::highlightJava);
    }

    private static void refreshEditorLineNumbers() {
        if (editorPane == null || editorLineNumbers == null) return;
        int lines = Math.max(1, editorPane.getDocument().getDefaultRootElement().getElementCount());
        StringBuilder text = new StringBuilder();
        for (int i = 1; i <= lines; i++) text.append(i).append(i == lines ? "" : "\n");
        editorLineNumbers.setText(text.toString());
    }

    private static void highlightJava() {
        if (editorPane == null || openEditorFile == null) return;
        String source = editorPane.getText();
        javax.swing.text.StyledDocument doc = editorPane.getStyledDocument();
        // Syntax colours are presentation metadata, not user edits. Detach the
        // UndoManager while applying attributes so Ctrl+Z reverses text only.
        if (editorUndoManager != null) doc.removeUndoableEditListener(editorUndoManager);
        try {
            javax.swing.text.SimpleAttributeSet normal = new javax.swing.text.SimpleAttributeSet();
            javax.swing.text.StyleConstants.setForeground(normal, TEXT);
            javax.swing.text.StyleConstants.setFontFamily(normal, Font.MONOSPACED);
            javax.swing.text.StyleConstants.setFontSize(normal, editorFontSize());
            doc.setCharacterAttributes(0, doc.getLength(), normal, true);
            if (!openEditorFile.getName().toLowerCase(Locale.ROOT).endsWith(".java")) return;
            applySyntaxPattern(doc, source, "\\b(abstract|assert|boolean|break|byte|case|catch|char|class|const|continue|default|do|double|else|enum|extends|final|finally|float|for|if|implements|import|instanceof|int|interface|long|native|new|package|private|protected|public|return|short|static|strictfp|super|switch|synchronized|this|throw|throws|transient|try|void|volatile|while|var|record|sealed|permits)\\b", new Color(196, 146, 255), true);
            applySyntaxPattern(doc, source, "\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'", new Color(152, 205, 145), false);
            applySyntaxPattern(doc, source, "//[^\\r\\n]*|/\\*[\\s\\S]*?\\*/", new Color(113, 140, 123), false);
            applySyntaxPattern(doc, source, "\\b\\d+(?:\\.\\d+)?\\b", new Color(226, 179, 105), false);
        } finally {
            if (editorUndoManager != null) doc.addUndoableEditListener(editorUndoManager);
        }
    }

    private static void applySyntaxPattern(javax.swing.text.StyledDocument doc, String source,
                                           String regex, Color color, boolean bold) {
        Matcher matcher = Pattern.compile(regex).matcher(source);
        javax.swing.text.SimpleAttributeSet attr = new javax.swing.text.SimpleAttributeSet();
        javax.swing.text.StyleConstants.setForeground(attr, color);
        javax.swing.text.StyleConstants.setBold(attr, bold);
        while (matcher.find()) doc.setCharacterAttributes(matcher.start(), matcher.end() - matcher.start(), attr, true);
    }

    private static boolean saveEditorFile() {
        if (openEditorFile == null || editorPane == null) { showError(t("Сначала открой файл в редакторе.")); return false; }
        try {
            if (projectFolder == null || !openEditorFile.toPath().toRealPath().startsWith(projectFolder.toPath().toRealPath())) {
                throw new SecurityException(t("Нельзя сохранять файл за пределами активного проекта."));
            }
            Files.writeString(openEditorFile.toPath(), editorPane.getText(), java.nio.charset.StandardCharsets.UTF_8);
            editorDirty = false;
            editorFileLabel.setText(openEditorFile.getName());
            editorStatusLabel.setText(t("Сохранено") + " · " + java.time.LocalTime.now().withNano(0));
            return true;
        } catch (IOException ex) { showError(t("Не удалось сохранить файл: ") + ex.getMessage()); return false; }
    }

    private static boolean saveEditorFileWithPrompt() {
        if (!editorDirty) return true;
        int answer = JOptionPane.showConfirmDialog(frame, t("Сохранить изменения в открытом файле?"),
                "VEXJAVA", JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (answer == JOptionPane.CANCEL_OPTION || answer == JOptionPane.CLOSED_OPTION) return false;
        return answer != JOptionPane.YES_OPTION || saveEditorFile();
    }

    private static void undoEditor() {
        if (editorUndoManager != null && editorUndoManager.canUndo()) {
            try { editorUndoManager.undo(); }
            catch (javax.swing.undo.CannotUndoException ignored) { }
        }
    }

    private static void redoEditor() {
        if (editorUndoManager != null && editorUndoManager.canRedo()) {
            try { editorUndoManager.redo(); }
            catch (javax.swing.undo.CannotRedoException ignored) { }
        }
    }

    private static void findInEditor() {
        if (editorPane == null || editorPane.getText().isEmpty()) return;
        String query = JOptionPane.showInputDialog(frame, t("Найти текст:"));
        if (query == null || query.isEmpty()) return;
        String source = editorPane.getText();
        int start = Math.max(0, editorPane.getCaretPosition());
        int at = source.indexOf(query, start);
        if (at < 0) at = source.indexOf(query);
        if (at < 0) { editorStatusLabel.setText(t("Совпадений не найдено")); return; }
        editorPane.requestFocusInWindow(); editorPane.select(at, at + query.length());
        editorStatusLabel.setText(t("Найдено совпадение"));
    }

    private static void convertLeadingTabs() {
        if (editorPane == null || openEditorFile == null) return;
        String[] lines = editorPane.getText().split("\\n", -1);
        StringBuilder output = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            int leadingTabs = 0;
            while (leadingTabs < line.length() && line.charAt(leadingTabs) == '\t') leadingTabs++;
            if (leadingTabs > 0) line = "    ".repeat(leadingTabs) + line.substring(leadingTabs);
            output.append(line); if (i + 1 < lines.length) output.append('\n');
        }
        editorPane.setText(output.toString());
        editorStatusLabel.setText(t("Табуляция преобразована; сохраните файл"));
    }

    private static int editorFontSize() {
        try {
            Object selected = editorFontSizeCombo == null ? null : editorFontSizeCombo.getSelectedItem();
            return Integer.parseInt(selected == null ? settings.getProperty("editorFontSize", "14") : String.valueOf(selected));
        } catch (NumberFormatException ignored) { return 14; }
    }

    private static void applyEditorPreferences() {
        if (editorPane == null) return;
        int size = editorFontSizeCombo != null && editorFontSizeCombo.getSelectedItem() != null
                ? Integer.parseInt(String.valueOf(editorFontSizeCombo.getSelectedItem())) : editorFontSize();
        editorPane.setFont(new Font(Font.MONOSPACED, Font.PLAIN, size));
        if (editorLineNumbers != null) editorLineNumbers.setFont(new Font(Font.MONOSPACED, Font.PLAIN, size));
        if (editorLineNumbers != null && editorPane.getParent() instanceof JViewport) {
            // Line-number visibility is applied by setting the row header's preferred width.
            boolean visible = editorLineNumbersCheck == null || editorLineNumbersCheck.isSelected();
            JScrollPane scroll = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, editorPane);
            if (scroll != null) scroll.setRowHeaderView(visible ? editorLineNumbers : null);
        }
        highlightJava();
    }

    private static void startEditorAutoSaveTimer() {
        if (editorAutoSaveTimer != null) editorAutoSaveTimer.stop();
        editorAutoSaveTimer = new javax.swing.Timer(45_000, e -> {
            if (editorDirty && editorAutoSaveCheck != null && editorAutoSaveCheck.isSelected()) saveEditorFile();
        });
        editorAutoSaveTimer.start();
    }

    private static void autoFindTools(boolean showResult) {
        File foundJdk = ToolchainManager.findJdk(appHomePath());
        File foundInno = ToolchainManager.findInnoCompiler(innoField == null ? "" : innoField.getText(), appHomePath());
        boolean any = false;
        if (foundJdk != null && jdkField != null) { jdkField.setText(foundJdk.getAbsolutePath()); any = true; }
        if (foundInno != null && innoField != null) { innoField.setText(foundInno.getAbsolutePath()); any = true; }
        String message = (foundJdk == null ? t("JDK не найдена") : t("JDK: ") + foundJdk.getAbsolutePath())
                + "  |  " + (foundInno == null ? t("Inno Setup: ") + t("не найден") : t("ISCC: ") + foundInno.getAbsolutePath());
        if (toolStatusLabel != null) toolStatusLabel.setText(message);
        if (any) saveSettings();
        if (showResult) JOptionPane.showMessageDialog(frame, message, "VEXJAVA", JOptionPane.INFORMATION_MESSAGE);
    }

    private static void verifyTools() {
        File jdk = jdkField == null ? null : new File(jdkField.getText().trim());
        File inno = ToolchainManager.findInnoCompiler(innoField == null ? "" : innoField.getText(), appHomePath());
        StringBuilder report = new StringBuilder();
        report.append(ToolchainManager.isWindows() ? "Windows: OK\\n" : "Windows: "+ToolchainManager.osDescription()+"\\n");
        report.append(ToolchainManager.isJdkHome(jdk) ? "[OK] JDK: " + jdk + "\\n" : "[ERROR] JDK javac/jar/jpackage not found\\n");
        report.append(inno != null ? "[OK] Inno Setup: " + inno + "\\n" : "[ERROR] ISCC.exe not found\\n");
        if (!ToolchainManager.isWindows()) report.append("\\n" + t("Создание Windows EXE требует запуска VEXJAVA в Windows."));
        JOptionPane.showMessageDialog(frame, report.toString(), t("Проверка инструментов"), JOptionPane.INFORMATION_MESSAGE);
    }

    private static Path appHomePath() {
        return Paths.get(System.getProperty("user.home"), ".vexjava").toAbsolutePath().normalize();
    }

    private static void startToolDownload(String kind) {
        if (!ToolchainManager.isWindows()) {
            showError(t("Автоматическая загрузка Windows-инструментов доступна только в Windows."));
            return;
        }
        if (downloadJdkButton != null) downloadJdkButton.setEnabled(false);
        if (downloadInnoButton != null) downloadInnoButton.setEnabled(false);
        if (findToolsButton != null) findToolsButton.setEnabled(false);
        if (verifyToolsButton != null) verifyToolsButton.setEnabled(false);
        toolProgressBar.setValue(0);
        SwingWorker<File, ToolProgress> worker = new SwingWorker<>() {
            @Override protected File doInBackground() throws Exception {
                ToolchainManager.ProgressListener listener = (percent, message) -> publish(new ToolProgress(percent, message));
                return "jdk".equals(kind)
                        ? ToolchainManager.downloadAndInstallLatestLtsJdk(appHomePath(), listener)
                        : ToolchainManager.downloadLatestInnoSetup(appHomePath(), listener);
            }
            @Override protected void process(List<ToolProgress> chunks) {
                if (chunks.isEmpty()) return;
                ToolProgress last = chunks.get(chunks.size() - 1);
                toolProgressBar.setValue(last.percent);
                toolStatusLabel.setText(last.message);
            }
            @Override protected void done() {
                try {
                    File result = get();
                    if ("jdk".equals(kind)) {
                        jdkField.setText(result.getAbsolutePath());
                        saveSettings();
                        toolStatusLabel.setText(t("JDK установлена и проверена") + ": " + result);
                        JOptionPane.showMessageDialog(frame, t("JDK установлена автоматически:") + "\\n" + result,
                                "VEXJAVA", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        boolean launch = JOptionPane.showConfirmDialog(frame,
                                t("Установщик Inno Setup скачан и цифровая подпись проверена. Запустить мастер установки сейчас?"),
                                "VEXJAVA", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE) == JOptionPane.YES_OPTION;
                        if (launch) ToolchainManager.launchInteractiveInstaller(result);
                        toolStatusLabel.setText(t("Inno Setup загружен; завершите мастер установки и нажмите «Найти автоматически»."));
                    }
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                    toolStatusLabel.setText(t("Ошибка загрузки инструмента") + ": " + cause.getMessage());
                    showError(t("Не удалось получить инструмент:") + "\\n" + cause.getMessage());
                } finally {
                    downloadJdkButton.setEnabled(true); downloadInnoButton.setEnabled(true);
                    findToolsButton.setEnabled(true); verifyToolsButton.setEnabled(true);
                }
            }
        };
        worker.execute();
    }

    private static final class ToolProgress {
        final int percent; final String message;
        ToolProgress(int percent, String message) { this.percent = percent; this.message = message; }
    }

    private static JPanel createHistoryPage() {
        JPanel p = pagePanel();
        heading(p, t("История сборок"), t("Ход текущей сборки и результаты."));

        JPanel statusCard = new JPanel();
        statusCard.setBackground(PANEL);
        statusCard.setBorder(new EmptyBorder(18, 18, 18, 18));
        statusCard.setLayout(new BoxLayout(statusCard, BoxLayout.Y_AXIS));
        statusCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        statusCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 190));

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        stageLabel = new JLabel(t("Ожидание сборки"));
        stageLabel.setForeground(TEXT);
        stageLabel.setFont(new Font("Segoe UI", Font.BOLD, 16));
        percentLabel = new JLabel("0%");
        percentLabel.setForeground(new Color(174, 160, 255));
        percentLabel.setFont(new Font("Segoe UI", Font.BOLD, 20));
        top.add(stageLabel, BorderLayout.WEST);
        top.add(percentLabel, BorderLayout.EAST);

        progressBar = new JProgressBar(0, 100);
        progressBar.setValue(0);
        progressBar.setStringPainted(false);
        progressBar.setForeground(PURPLE);
        progressBar.setBackground(new Color(54, 58, 74));
        progressBar.setBorderPainted(false);
        progressBar.setPreferredSize(new Dimension(700, 10));
        progressBar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 10));

        JPanel times = new JPanel(new GridLayout(1, 2, 12, 0));
        times.setOpaque(false);
        elapsedLabel = new JLabel(t("Прошло: 00:00"));
        etaLabel = new JLabel(t("Осталось: —"));
        elapsedLabel.setForeground(MUTED);
        etaLabel.setForeground(MUTED);
        times.add(elapsedLabel);
        times.add(etaLabel);

        statusCard.add(top);
        statusCard.add(Box.createVerticalStrut(18));
        statusCard.add(progressBar);
        statusCard.add(Box.createVerticalStrut(14));
        statusCard.add(times);

        JLabel stepsTitle = new JLabel(t("Этапы"));
        stepsTitle.setForeground(TEXT);
        stepsTitle.setFont(new Font("Segoe UI", Font.BOLD, 15));
        stepsTitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        logArea = new JTextArea(14, 70);
        styleArea(logArea);
        logArea.setEditable(false);
        logArea.setLineWrap(true);
        logArea.setWrapStyleWord(true);
        logArea.setFont(new Font("Consolas", Font.PLAIN, 12));
        JScrollPane logScroll = new JScrollPane(logArea);
        styleScroll(logScroll);
        logScroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        logScroll.setPreferredSize(new Dimension(700, 280));
        logScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 300));

        p.add(statusCard);
        p.add(Box.createVerticalStrut(18));
        p.add(stepsTitle);
        p.add(Box.createVerticalStrut(10));
        p.add(logScroll);
        p.add(Box.createVerticalStrut(10));

        JPanel historyActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        historyActions.setOpaque(false);
        JButton openFolder = actionButton(t("Открыть папку результата"));
        openFolder.addActionListener(e -> openOutputDirectory());
        JButton saveLog = actionButton(t("Сохранить журнал"));
        saveLog.addActionListener(e -> saveBuildLog());
        JButton runInstaller = actionButton(t("Запустить последний установщик"));
        runInstaller.addActionListener(e -> openLastInstaller());
        historyActions.add(openFolder);
        historyActions.add(saveLog);
        historyActions.add(runInstaller);
        historyActions.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(historyActions);
        p.add(Box.createVerticalStrut(18));
        JLabel recentTitle = sectionLabel(t("ПОСЛЕДНИЕ СБОРКИ"));
        p.add(recentTitle);
        p.add(Box.createVerticalStrut(8));
        historySearchField = new JTextField();
        historySearchField.setForeground(TEXT);
        historySearchField.setCaretColor(TEXT);
        historySearchField.setBackground(PANEL);
        historySearchField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(55, 59, 76)),
                new EmptyBorder(9, 11, 9, 11)));
        historySearchField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        historySearchField.setAlignmentX(Component.LEFT_ALIGNMENT);
        historySearchField.setToolTipText("Фильтр по названию, дате или результату");
        p.add(historySearchField);
        p.add(Box.createVerticalStrut(7));
        historyListModel = new DefaultListModel<>();
        JList<String> historyList = new JList<>(historyListModel);
        historyList.setBackground(PANEL);
        historyList.setForeground(TEXT);
        historyList.setSelectionBackground(PURPLE);
        historyList.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        historyList.setFixedCellHeight(31);
        JScrollPane historyScroll = new JScrollPane(historyList);
        styleScroll(historyScroll);
        historyScroll.setPreferredSize(new Dimension(700, 170));
        historyScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 170));
        historyScroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(historyScroll);
        historySearchField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { refreshHistory(); }
            public void removeUpdate(DocumentEvent e) { refreshHistory(); }
            public void changedUpdate(DocumentEvent e) { refreshHistory(); }
        });
        refreshHistory();
        return p;
    }

    private static JTextField addField(JPanel p, String label) {
        JLabel l = new JLabel(label);
        l.setForeground(MUTED);
        l.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);

        JTextField f = new JTextField();
        f.setForeground(TEXT);
        f.setCaretColor(TEXT);
        f.setBackground(PANEL);
        f.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(55, 59, 76)),
                new EmptyBorder(9, 11, 9, 11)));
        f.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        f.setToolTipText("Укажи значение для параметра сборки");
        f.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        f.setAlignmentX(Component.LEFT_ALIGNMENT);

        p.add(l);
        p.add(Box.createVerticalStrut(5));
        p.add(f);
        p.add(Box.createVerticalStrut(11));
        return f;
    }

    private static HoverButton actionButton(String text) {
        return makeButton(text, PURPLE, PURPLE_HOVER);
    }

    private static JCheckBox makeCheckBox(String text) {
        JCheckBox check = new JCheckBox(text);
        check.setOpaque(false);
        check.setForeground(TEXT);
        check.setFocusPainted(false);
        check.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        check.setAlignmentX(Component.LEFT_ALIGNMENT);
        return check;
    }

    private static HoverButton makeButton(String text, Color normal, Color hover) {
        HoverButton b = new HoverButton(text, normal, hover);
        b.setForeground(Color.WHITE);
        b.setFont(new Font("Segoe UI", Font.BOLD, 13));
        b.setFocusPainted(false);
        b.setBorder(new EmptyBorder(10, 16, 10, 16));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 43));
        return b;
    }

    private static class HoverButton extends JButton {
        private static final long serialVersionUID = 1L;
        private Color normal;
        private Color hover;

        HoverButton(String text, Color normal, Color hover) {
            super(text);
            this.normal = normal;
            this.hover = hover;
            setOpaque(false);
            setBackground(normal);
            setBorderPainted(false);
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    if (isEnabled()) setBackground(HoverButton.this.hover);
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    setBackground(HoverButton.this.normal);
                }

                @Override
                public void mousePressed(MouseEvent e) {
                    if (isEnabled()) setBackground(HoverButton.this.hover.darker());
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (isEnabled()) {
                        Point point = e.getPoint();
                        setBackground(contains(point)
                                ? HoverButton.this.hover
                                : HoverButton.this.normal);
                    }
                }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(isEnabled() ? getBackground() : new Color(57, 59, 71));
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
            } finally {
                g.dispose();
            }
            super.paintComponent(graphics);
        }

        void setHoverColors(Color normal, Color hover) {
            this.normal = normal;
            this.hover = hover;
            setBackground(normal);
        }
    }

    private static void styleArea(JTextArea area) {
        area.setBackground(PANEL);
        area.setForeground(TEXT);
        area.setCaretColor(TEXT);
        area.setBorder(new EmptyBorder(12, 12, 12, 12));
    }

    private static void styleScroll(JScrollPane sp) {
        sp.setBorder(BorderFactory.createLineBorder(new Color(43, 47, 62)));
        sp.getViewport().setBackground(PANEL);
    }

    // -------------------------
    // Project selection/check
    // -------------------------


    // Векторная иконка папки: не использует emoji или символы шрифта.
    private static final class FolderIcon implements Icon {
        private final Color color;

        FolderIcon(Color color) {
            this.color = color;
        }

        @Override
        public int getIconWidth() {
            return 20;
        }

        @Override
        public int getIconHeight() {
            return 18;
        }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(color);
                g.fillRoundRect(x + 1, y + 4, 18, 12, 3, 3);
                g.fillRoundRect(x + 2, y + 1, 8, 6, 2, 2);
                g.setColor(new Color(255, 255, 255, 105));
                g.setStroke(new BasicStroke(1f));
                g.drawRoundRect(x + 1, y + 4, 17, 11, 3, 3);
            } finally {
                g.dispose();
            }
        }
    }

    // Современный встроенный выбор папки в стиле VEXJAVA.
    // Больше не используем стандартный JFileChooser для выбора директорий.

    private static File chooseFolderDialog(File initialFolder) {
        javax.swing.filechooser.FileSystemView fs =
                javax.swing.filechooser.FileSystemView.getFileSystemView();

        JDialog dialog = new JDialog(frame, t("Выбор папки — VEXJAVA"), true);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.setSize(900, 590);
        dialog.setMinimumSize(new Dimension(720, 450));
        dialog.setLocationRelativeTo(frame);

        JPanel root = new JPanel(new BorderLayout(12, 12));
        root.setBackground(BG);
        root.setBorder(new EmptyBorder(15, 17, 15, 17));

        // Верхняя часть окна
        JLabel title = new JLabel(t("Выберите папку"));
        title.setForeground(TEXT);
        title.setFont(new Font("Segoe UI", Font.BOLD, 21));

        JTextField address = new JTextField();
        address.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        address.setForeground(TEXT);
        address.setCaretColor(TEXT);
        address.setBackground(PANEL);
        address.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(65, 69, 88)),
                new EmptyBorder(9, 11, 9, 11)
        ));

        // Список папок
        DefaultListModel<File> model = new DefaultListModel<>();
        JList<File> list = new JList<>(model);
        list.setBackground(PANEL);
        list.setForeground(TEXT);
        list.setSelectionBackground(PURPLE);
        list.setSelectionForeground(Color.WHITE);
        list.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        list.setFixedCellHeight(38);

        // Используем настоящие значки Windows, а не символы или emoji
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index,
                    boolean selected, boolean focus) {

                JLabel label = (JLabel) super.getListCellRendererComponent(
                        list, "", index, selected, focus);

                File file = (File) value;
                String name = fs.getSystemDisplayName(file);

                if (name == null || name.isBlank()) {
                    name = file.getName();
                }
                if (name == null || name.isBlank()) {
                    name = file.getAbsolutePath();
                }

                label.setText(name);

                try {
                    label.setIcon(fs.getSystemIcon(file));
                } catch (Exception ignored) {
                    label.setIcon(UIManager.getIcon("FileView.directoryIcon"));
                }

                label.setIconTextGap(12);
                label.setFont(new Font("Segoe UI", Font.PLAIN, 13));
                label.setBorder(new EmptyBorder(5, 12, 5, 8));
                label.setOpaque(true);
                label.setBackground(selected ? PURPLE : PANEL);
                label.setForeground(selected ? Color.WHITE : TEXT);

                return label;
            }
        });

        final File[] current = {
                initialFolder != null && initialFolder.isDirectory()
                        ? initialFolder
                        : new File(System.getProperty("user.home"))
        };

        final File[] result = {null};
        final boolean[] computerView = {false};

        // Адресная строка
        Runnable showComputer = () -> {
            computerView[0] = true;
            current[0] = null;
            address.setText("Этот компьютер");
            model.clear();

            File[] roots = File.listRoots();

            if (roots != null) {
                for (File drive : roots) {
                    model.addElement(drive);
                }
            }
        };

        // Обновление списка папок
        Runnable refresh = () -> {
            if (current[0] == null) {
                showComputer.run();
                return;
            }

            computerView[0] = false;
            address.setText(current[0].getAbsolutePath());
            model.clear();

            File[] folders;

            try {
                folders = current[0].listFiles(File::isDirectory);
            } catch (SecurityException ex) {
                folders = null;
            }

            if (folders != null) {
                Arrays.sort(folders, Comparator.comparing(
                        File::getName,
                        String.CASE_INSENSITIVE_ORDER
                ));

                for (File folder : folders) {
                    model.addElement(folder);
                }
            }

            list.clearSelection();
        };

        // Переход по адресу
        address.addActionListener(e -> {
            File target = new File(address.getText().trim());

            if (target.isDirectory()) {
                current[0] = target;
                refresh.run();
            } else {
                Toolkit.getDefaultToolkit().beep();
                address.setText(current[0] == null
                        ? t("Этот компьютер")
                        : current[0].getAbsolutePath());
            }
        });

        // Верхняя панель
        JButton back = actionButton(t("←  Назад"));
        back.addActionListener(e -> {
            if (computerView[0] || current[0] == null) return;

            File parent = current[0].getParentFile();

            if (parent == null) {
                showComputer.run();
            } else {
                current[0] = parent;
                refresh.run();
            }
        });

        JButton computer = actionButton(t("Этот компьютер"));
        computer.addActionListener(e -> showComputer.run());

        JButton refreshButton = actionButton(t("Обновить"));
        refreshButton.addActionListener(e -> refresh.run());

        JPanel toolbarButtons = new JPanel(
                new FlowLayout(FlowLayout.RIGHT, 7, 0));
        toolbarButtons.setOpaque(false);
        toolbarButtons.add(back);
        toolbarButtons.add(computer);
        toolbarButtons.add(refreshButton);

        JPanel toolbar = new JPanel(new BorderLayout(8, 0));
        toolbar.setOpaque(false);
        toolbar.add(address, BorderLayout.CENTER);
        toolbar.add(toolbarButtons, BorderLayout.EAST);

        // Левая панель быстрого доступа
        DefaultListModel<File> placesModel = new DefaultListModel<>();
        JList<File> places = new JList<>(placesModel);

        places.setBackground(SIDEBAR);
        places.setForeground(TEXT);
        places.setSelectionBackground(PURPLE);
        places.setSelectionForeground(Color.WHITE);
        places.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        places.setFixedCellHeight(38);

        places.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index,
                    boolean selected, boolean focus) {

                JLabel label = (JLabel) super.getListCellRendererComponent(
                        list, "", index, selected, focus);

                File file = (File) value;
                String name = file.getName();

                if (name == null || name.isBlank()) {
                    name = file.getAbsolutePath();
                }

                label.setText(name);

                try {
                    label.setIcon(fs.getSystemIcon(file));
                } catch (Exception ignored) {
                    label.setIcon(UIManager.getIcon("FileView.directoryIcon"));
                }

                label.setIconTextGap(9);
                label.setBorder(new EmptyBorder(5, 9, 5, 5));
                label.setOpaque(true);
                label.setBackground(selected ? PURPLE : SIDEBAR);
                label.setForeground(selected ? Color.WHITE : TEXT);

                return label;
            }
        });

        File home = new File(System.getProperty("user.home"));
        File desktop = fs.getHomeDirectory();
        File documents = new File(home, "Documents");
        File downloads = new File(home, "Downloads");

        File[] quickPlaces = {
                desktop, documents, downloads
        };

        for (File place : quickPlaces) {
            if (place != null && place.isDirectory()
                    && !placesModel.contains(place)) {
                placesModel.addElement(place);
            }
        }

        places.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting()) return;

            File selected = places.getSelectedValue();

            if (selected != null && selected.isDirectory()) {
                current[0] = selected;
                refresh.run();
            }
        });

        JScrollPane placesScroll = new JScrollPane(places);
        placesScroll.setPreferredSize(new Dimension(185, 400));
        placesScroll.setBorder(BorderFactory.createMatteBorder(
                0, 0, 0, 1, new Color(55, 59, 76)));
        placesScroll.getViewport().setBackground(SIDEBAR);

        // Центральная область
        JScrollPane folderScroll = new JScrollPane(list);
        folderScroll.setBorder(BorderFactory.createLineBorder(
                new Color(55, 59, 76)));
        folderScroll.getViewport().setBackground(PANEL);

        JLabel status = new JLabel(t("Готово"));
        status.setForeground(MUTED);
        status.setFont(new Font("Segoe UI", Font.PLAIN, 11));

        list.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting()) return;

            File selected = list.getSelectedValue();

            if (selected != null) {
                status.setText(selected.getAbsolutePath());
            } else {
                status.setText("Готово");
            }
        });

        // Двойной щелчок открывает папку
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    File selected = list.getSelectedValue();

                    if (selected != null && selected.isDirectory()) {
                        current[0] = selected;
                        refresh.run();
                    }
                }
            }
        });

        JPanel center = new JPanel(new BorderLayout(10, 0));
        center.setOpaque(false);
        center.add(placesScroll, BorderLayout.WEST);

        JPanel browser = new JPanel(new BorderLayout(0, 9));
        browser.setOpaque(false);
        browser.add(toolbar, BorderLayout.NORTH);
        browser.add(folderScroll, BorderLayout.CENTER);
        browser.add(status, BorderLayout.SOUTH);

        center.add(browser, BorderLayout.CENTER);

        // Нижняя панель
        HoverButton cancel = actionButton(t("Отмена"));
        cancel.setBackground(new Color(54, 57, 72));
        cancel.setHoverColors(
                new Color(54, 57, 72),
                new Color(75, 79, 98));

        JButton select = actionButton(t("Выбрать папку"));
        select.addActionListener(e -> {
            File selected = list.getSelectedValue();

            if (selected != null && selected.isDirectory()) {
                result[0] = selected;
            } else if (current[0] != null && current[0].isDirectory()) {
                result[0] = current[0];
            }

            if (result[0] == null) {
                Toolkit.getDefaultToolkit().beep();
                return;
            }

            dialog.dispose();
        });

        cancel.addActionListener(e -> dialog.dispose());

        JPanel footerButtons = new JPanel(
                new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footerButtons.setOpaque(false);
        footerButtons.add(cancel);
        footerButtons.add(select);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);

        JLabel hint = new JLabel(
                t("Двойной щелчок — открыть папку"));
        hint.setForeground(MUTED);

        footer.add(hint, BorderLayout.WEST);
        footer.add(footerButtons, BorderLayout.EAST);

        // Сборка окна
        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.add(title);
        header.add(Box.createVerticalStrut(12));

        root.add(header, BorderLayout.NORTH);
        root.add(center, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);

        dialog.setContentPane(root);

        refresh.run();
        dialog.setVisible(true);

        return result[0];
    }


    private static void chooseProject() {
        File selectedFolder = chooseFolderDialog(projectFolder != null ? projectFolder
                : new File(System.getProperty("user.home")));
        if (selectedFolder != null) {
            if (editorDirty && !saveEditorFileWithPrompt()) return;
            projectFolder = selectedFolder;
            if (!knownProjects.contains(projectFolder.getAbsolutePath())) {
                knownProjects.add(projectFolder.getAbsolutePath());
            }
            updateProjectList();
            projectLabel.setText("Выбран проект: " + projectFolder.getAbsolutePath());
            if (nameField != null && nameField.getText().isBlank()) {
                nameField.setText(projectFolder.getName());
            }
            String detected = detectMainClass(new File(projectFolder, "src"));
            if (!detected.isBlank() && mainClassField != null) {
                mainClassField.setText(detected);
            }
            saveSettings();
        }
    }

    private static String detectMainClass(File src) {
        if (src == null || !src.isDirectory()) return "";
        Pattern mainPattern = Pattern.compile(
                "(?m)((?:(?:public|protected|private|static|final|synchronized)\\s+)*)void\\s+main\\s*\\(\\s*(?:java\\.lang\\.)?String\\s*(?:\\[\\s*\\]|\\.\\.\\.)\\s+\\w+\\s*\\)");
        Pattern packagePattern = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;");
        Pattern publicClassPattern = Pattern.compile("(?m)\\bpublic\\s+(?:(?:final|abstract)\\s+)?class\\s+([\\w$]+)");
        try (Stream<Path> paths = Files.walk(src.toPath())) {
            List<Path> javaFiles = paths.filter(path -> path.toString().endsWith(".java"))
                    .sorted().collect(Collectors.toList());
            for (Path path : javaFiles) {
                String code = Files.readString(path, java.nio.charset.StandardCharsets.UTF_8);
                String searchableCode = maskJavaCommentsAndStrings(code);
                Matcher mainMatcher = mainPattern.matcher(searchableCode);
                boolean hasPublicStaticMain = false;
                while (mainMatcher.find()) {
                    String modifiers = mainMatcher.group(1);
                    if (modifiers.contains("static") && modifiers.contains("public")) {
                        hasPublicStaticMain = true;
                        break;
                    }
                }
                if (!hasPublicStaticMain) continue;
                Matcher packageMatcher = packagePattern.matcher(searchableCode);
                String packageName = packageMatcher.find() ? packageMatcher.group(1) : "";
                Matcher classMatcher = publicClassPattern.matcher(searchableCode);
                String className = classMatcher.find()
                        ? classMatcher.group(1)
                        : path.getFileName().toString().replaceFirst("\\.java$", "");
                return packageName.isBlank() ? className : packageName + "." + className;
            }
        } catch (IOException | SecurityException ignored) {
            // The caller can enter the main class manually if a source cannot be read.
        }
        return "";
    }

    private static String maskJavaCommentsAndStrings(String source) {
        StringBuilder result = new StringBuilder(source.length());
        final int CODE = 0, LINE_COMMENT = 1, BLOCK_COMMENT = 2, STRING = 3, CHARACTER = 4, TEXT_BLOCK = 5;
        int state = CODE;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            char next = i + 1 < source.length() ? source.charAt(i + 1) : '\0';
            char next2 = i + 2 < source.length() ? source.charAt(i + 2) : '\0';
            if (state == CODE) {
                if (c == '/' && next == '/') { result.append("  "); i++; state = LINE_COMMENT; }
                else if (c == '/' && next == '*') { result.append("  "); i++; state = BLOCK_COMMENT; }
                else if (c == '"' && next == '"' && next2 == '"') { result.append("   "); i += 2; state = TEXT_BLOCK; }
                else if (c == '"') { result.append(' '); state = STRING; }
                else if (c == '\'') { result.append(' '); state = CHARACTER; }
                else result.append(c);
            } else if (state == LINE_COMMENT) {
                if (c == '\n' || c == '\r') { result.append(c); state = CODE; }
                else result.append(' ');
            } else if (state == BLOCK_COMMENT) {
                if (c == '*' && next == '/') { result.append("  "); i++; state = CODE; }
                else result.append(c == '\n' || c == '\r' ? c : ' ');
            } else if (state == STRING || state == CHARACTER) {
                if (c == '\\' && i + 1 < source.length()) { result.append("  "); i++; }
                else if ((state == STRING && c == '"') || (state == CHARACTER && c == '\'')) {
                    result.append(' '); state = CODE;
                } else result.append(c == '\n' || c == '\r' ? c : ' ');
            } else if (state == TEXT_BLOCK) {
                if (c == '"' && next == '"' && next2 == '"') { result.append("   "); i += 2; state = CODE; }
                else result.append(c == '\n' || c == '\r' ? c : ' ');
            }
        }
        return result.toString();
    }

    private static void checkProject() {
        if (projectFolder == null) {
            showError(t("Сначала выбери проект."));
            return;
        }

        StringBuilder report = new StringBuilder(t("ПРОВЕРКА ПРОЕКТА VEXJAVA\n\n"));
        File src = new File(projectFolder, "src");
        File lib = new File(projectFolder, "lib");

        report.append(src.isDirectory() ? t("[OK] Папка src найдена\n")
                : t("[ОШИБКА] Папка src не найдена\n"));
        report.append(lib.isDirectory() ? t("[OK] Папка lib найдена\n")
                : t("[ИНФО] Папка lib не найдена\n"));

        String detectedMain = detectMainClass(src);
        String main = mainClassField != null && !mainClassField.getText().isBlank()
                ? mainClassField.getText().trim() : detectedMain;
        report.append(main.isBlank() ? t("[ОШИБКА] Главный класс не найден\n")
                : (main.matches("[A-Za-z_$][\\w$]*(\\.[A-Za-z_$][\\w$]*)*")
                ? t("[OK] Главный класс: ") + main + "\n"
                : t("[ОШИБКА] Некорректное имя главного класса: ") + main + "\n"));

        String jdk = getJdkPath();
        for (String tool : List.of("javac.exe", "jar.exe", "jpackage.exe")) {
            report.append(new File(jdk, "bin/" + tool).exists()
                    ? "[OK] " + tool + t(" найден\n")
                    : t("[ОШИБКА] ") + tool + t(" не найден\n"));
        }

        File inno = findInnoCompiler();
        report.append(inno != null
                ? "[OK] Inno Setup: " + inno.getAbsolutePath() + "\n"
                : t("[ОШИБКА] ISCC.exe не найден — установщик создать не получится\n"));
        File outputDirectory = outputField == null || outputField.getText().isBlank()
                ? null : new File(outputField.getText().trim());
        if (outputDirectory != null) {
            File writableTarget = outputDirectory.exists() ? outputDirectory : outputDirectory.getParentFile();
            report.append(writableTarget != null && writableTarget.exists() && writableTarget.canWrite()
                    ? t("[OK] Папка результата доступна для записи\n")
                    : t("[ПРЕДУПРЕЖДЕНИЕ] Проверь права на папку результата\n"));
        }

        if (lib.isDirectory()) {
            try (Stream<Path> files = Files.list(lib.toPath())) {
                long count = files.filter(f -> f.toString().toLowerCase().endsWith(".jar")).count();
                report.append(t("[OK] JAR-библиотек: ")).append(count).append("\n");
            } catch (IOException ex) {
                report.append(t("[ОШИБКА] Не удалось проверить lib\n"));
            }
        }

        report.append("\nSMART BUILD:\n");
        if (main.isBlank()) report.append(t("[РЕКОМЕНДАЦИЯ] Укажи главный класс вручную.\n"));
        if (!new File(projectFolder, "lib").isDirectory())
            report.append(t("[РЕКОМЕНДАЦИЯ] Если проекту нужны внешние JAR, создай папку lib.\n"));
        if (iconField != null && !iconField.getText().isBlank() && !new File(iconField.getText().trim()).isFile())
            report.append(t("[ПРЕДУПРЕЖДЕНИЕ] Файл иконки не найден.\n"));
        report.append(t("[ИНФО] Компиляция выполняется перед созданием установщика — ошибки будут показаны в журнале.\n"));
        JOptionPane.showMessageDialog(frame, report.toString(),
                t("Проверка проекта"), JOptionPane.INFORMATION_MESSAGE);
    }

    private static void chooseFile(JTextField field, String description, String extension) {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter(description, extension));
        if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
            field.setText(chooser.getSelectedFile().getAbsolutePath());
        }
    }

    private static void chooseDirectory(JTextField field) {
        File initial = field.getText().isBlank() ? new File(System.getProperty("user.home"))
                : new File(field.getText().trim());
        File selected = chooseFolderDialog(initial);
        if (selected != null) field.setText(selected.getAbsolutePath());
    }

    private static String getJdkPath() {
        if (jdkField != null && !jdkField.getText().isBlank()) return jdkField.getText().trim();
        File detected = ToolchainManager.findJdk(appHomePath());
        return detected == null ? "" : detected.getAbsolutePath();
    }

    // -------------------------
    // Build orchestration
    // -------------------------

    private static final class BuildConfig {
        final File project;
        final String name, version, mainClass, iconPath, outputPath, jdkPath, innoPath;
        final boolean separateOutput, allowInstallDirectory, askDesktopShortcut, openAfterBuild;
        final boolean compilerWarnings, debugSymbols, copyResources;
        final boolean parameterNames, warningsAsErrors;
        final String targetRelease;

        BuildConfig(File project, String name, String version, String mainClass,
                    String iconPath, String outputPath, String jdkPath, String innoPath,
                    boolean separateOutput, boolean allowInstallDirectory,
                    boolean askDesktopShortcut, boolean openAfterBuild,
                    boolean compilerWarnings, boolean debugSymbols, boolean copyResources,
                    boolean parameterNames, boolean warningsAsErrors, String targetRelease) {
            this.project = project; this.name = name; this.version = version;
            this.mainClass = mainClass; this.iconPath = iconPath; this.outputPath = outputPath;
            this.jdkPath = jdkPath; this.innoPath = innoPath;
            this.separateOutput = separateOutput; this.allowInstallDirectory = allowInstallDirectory;
            this.askDesktopShortcut = askDesktopShortcut; this.openAfterBuild = openAfterBuild;
            this.compilerWarnings = compilerWarnings; this.debugSymbols = debugSymbols;
            this.copyResources = copyResources; this.parameterNames = parameterNames;
            this.warningsAsErrors = warningsAsErrors; this.targetRelease = targetRelease;
        }
    }

    private static BuildConfig snapshotBuildConfig() {
        return new BuildConfig(projectFolder, nameField.getText().trim(), versionField.getText().trim(),
                mainClassField.getText().trim(), iconField.getText().trim(), outputField.getText().trim(),
                getJdkPath(), innoField == null ? "" : innoField.getText().trim(),
                separateOutputFolderCheck != null && separateOutputFolderCheck.isSelected(),
                installDirChooserCheck != null && installDirChooserCheck.isSelected(),
                shortcutPromptCheck != null && shortcutPromptCheck.isSelected(),
                openOutputAfterBuildCheck != null && openOutputAfterBuildCheck.isSelected(),
                compilerWarningsCheck != null && compilerWarningsCheck.isSelected(),
                debugSymbolsCheck != null && debugSymbolsCheck.isSelected(),
                copyResourcesCheck != null && copyResourcesCheck.isSelected(),
                parameterNamesCheck != null && parameterNamesCheck.isSelected(),
                warningsAsErrorsCheck != null && warningsAsErrorsCheck.isSelected(),
                targetReleaseCombo == null ? settings.getProperty("targetRelease", "Auto")
                        : String.valueOf(targetReleaseCombo.getSelectedItem()));
    }

    private static String validateBuildConfig(BuildConfig config) {
        if (config.project == null || !config.project.isDirectory()) return t("Сначала выбери существующую папку Java-проекта.");
        if (config.name.isBlank()) return t("Укажи название приложения.");
        if (sanitizeAppName(config.name).isBlank()) return t("Название приложения содержит недопустимые символы.");
        if (!isValidVersion(config.version)) return t("Версия должна состоять из чисел через точку, например 1.0 или 1.2.3.");
        if (!config.mainClass.matches("[A-Za-z_$][\\w$]*(\\.[A-Za-z_$][\\w$]*)*")) return t("Укажи корректное имя главного класса, например app.Main.");
        if (!new File(config.project, "src").isDirectory()) return t("В проекте отсутствует папка src.");
        if (config.outputPath.isBlank()) return t("Укажи папку для результата.");
        File output = new File(config.outputPath);
        if (output.exists() && !output.isDirectory()) return t("Путь результата указывает на файл, а не на папку.");
        if (config.jdkPath.isBlank()) return t("Не удалось определить путь к JDK. Укажи его в настройках.");
        File jdk = new File(config.jdkPath);
        for (String tool : List.of("javac.exe", "jar.exe", "jpackage.exe")) {
            if (!new File(jdk, "bin" + File.separator + tool).isFile()) {
                return t("В выбранной JDK не найден ") + tool + t(". Нужна JDK для Windows-сборки.");
            }
        }
        if (findInnoCompiler(config.innoPath) == null) return t("Не найден ISCC.exe. Укажи путь к Inno Setup Compiler в настройках.");
        if (!config.iconPath.isBlank() && !new File(config.iconPath).isFile()) return t("Файл иконки не найден: ") + config.iconPath;
        return "";
    }

    private static boolean isValidVersion(String version) {
        return version != null && version.matches("\\d+(\\.\\d+)*");
    }

    private static String sanitizeAppName(String name) {
        if (name == null) return "";
        String normalized = name.trim().replaceAll("[^\\p{L}\\p{N}_-]+", "_")
                .replaceAll("_+", "_").replaceAll("^[_-]+|[_-]+$", "");
        if (normalized.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])")) {
            normalized = "_" + normalized;
        }
        return normalized;
    }

    private static void startBuild() {
        if (activeWorker != null && !activeWorker.isDone()) return;
        BuildConfig config = snapshotBuildConfig();
        String validationError = validateBuildConfig(config);
        if (!validationError.isEmpty()) { showError(validationError); return; }

        saveSettings();
        cardLayout.show(pages, "history");
        setActiveNav("history");
        logArea.setText("VEXJAVA BUILD\nПодготовка проекта: " + config.name + "\n");
        setProgress(0, t("Подготовка сборки"));
        buildStartedAt = System.currentTimeMillis();
        cancelRequested = false;
        buildButton.setEnabled(false);
        cancelButton.setEnabled(true);

        elapsedTimer = new javax.swing.Timer(1000, e -> {
            updateTimeLabels();
            updateMemoryLabel();
        });
        elapsedTimer.start();

        activeWorker = new SwingWorker<>() {
            @Override protected Boolean doInBackground() {
                try {
                    return buildProject(config, (stage, message, progress) ->
                            publish(new BuildEvent(stage, message, progress)));
                } catch (Exception ex) {
                    publish(new BuildEvent("ERROR", t("[ОШИБКА] ") + ex.getMessage(), -1));
                    return false;
                }
            }

            @Override protected void process(List<BuildEvent> events) {
                for (BuildEvent event : events) {
                    if (event.progress >= 0) Main.setProgress(event.progress, event.stage);
                    appendLog(event.message);
                }
            }

            @Override protected void done() {
                if (elapsedTimer != null) elapsedTimer.stop();
                buildButton.setEnabled(true);
                cancelButton.setEnabled(false);
                boolean ok = false;
                boolean cancelled = isCancelled() || cancelRequested;
                try { if (!cancelled) ok = get(); }
                catch (CancellationException ignored) { cancelled = true; }
                catch (Exception ignored) { ok = false; }

                if (cancelled) {
                    Main.setProgress(progressBar.getValue(), t("Сборка остановлена"));
                    appendLog(t("[ОТМЕНЕНО] Сборка остановлена пользователем."));
                } else if (ok) {
                    Main.setProgress(100, t("Сборка успешно завершена"));
                    appendLog(t("[УСПЕХ] Установщик создан."));
                    if (config.openAfterBuild) openOutputDirectory(config);
                } else {
                    appendLog(t("[ОШИБКА] Сборка не завершена."));
                    stageLabel.setForeground(RED);
                }
                String outcome = cancelled ? t("Отменено") : (ok ? t("Успешно") : t("Ошибка"));
                String record = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss")
                        .format(new Date()) + " | " + config.name + " " + config.version
                        + " | " + outcome;
                history.add(record);
                if (history.size() > 200) history.remove(0);
                refreshHistory();
                saveSettings();
            }
        };
        activeWorker.execute();
    }

    private static void cancelBuild() {
        cancelRequested = true;
        Process process = activeProcess;
        destroyProcessTree(process);
        if (activeWorker != null && !activeWorker.isDone()) activeWorker.cancel(true);
        appendLog(t("[ОТМЕНА] Запрошена остановка процесса сборки..."));
        if (elapsedTimer != null) elapsedTimer.stop();
    }

    private static void destroyProcessTree(Process process) {
        if (process == null) return;
        try {
            process.descendants().forEach(handle -> {
                try { handle.destroyForcibly(); } catch (Exception ignored) { }
            });
            process.destroyForcibly();
        } catch (Exception ignored) {
            // The process may already have exited.
        }
    }

    private static class BuildEvent {
        final String stage;
        final String message;
        final int progress;

        BuildEvent(String stage, String message, int progress) {
            this.stage = stage;
            this.message = message;
            this.progress = progress;
        }
    }

    private interface BuildLog {
        void add(String stage, String message, int progress);
    }


    private static boolean buildProject(BuildConfig config, BuildLog log) throws Exception {
        File root = config.project;
        File src = new File(root, "src");
        File lib = new File(root, "lib");

        File outputBase = new File(config.outputPath).getAbsoluteFile();
        Files.createDirectories(outputBase.toPath());

        String appName = sanitizeAppName(config.name);
        String version = config.version;
        String mainClass = config.mainClass;

        File output = outputBase;
        if (config.separateOutput) {
            output = new File(outputBase, appName + "-" + version);
        }
        Files.createDirectories(output.toPath());

        String jdk = config.jdkPath;
        File javac = new File(jdk, "bin/javac.exe");
        File jarTool = new File(jdk, "bin/jar.exe");
        File jpackage = new File(jdk, "bin/jpackage.exe");

        if (!javac.isFile() || !jarTool.isFile() || !jpackage.isFile()) {
            throw new Exception(
                    t("Не найдены javac.exe, jar.exe или jpackage.exe. Проверь JDK."));
        }

        File iscc = findInnoCompiler(config.innoPath);
        if (iscc == null || !iscc.isFile()) {
            throw new Exception(
                    t("Не найден ISCC.exe. Укажи путь к Inno Setup Compiler в настройках."));
        }

        if (!src.isDirectory()) {
            throw new Exception(t("В проекте отсутствует папка src."));
        }

        File temp = Files.createTempDirectory(
                output.toPath(), "vexjava-build-").toFile();

        try {
            File classes = new File(temp, "classes");
            File input = new File(temp, "input");
            File libs = new File(input, "lib");
            File imageRoot = new File(temp, "app-image");

            Files.createDirectories(classes.toPath());
            Files.createDirectories(libs.toPath());
            Files.createDirectories(imageRoot.toPath());

            log.add(t("Поиск исходных файлов"),
                    t("1. Поиск исходных файлов..."), 5);

            List<File> javaFiles;
            try (Stream<Path> paths = Files.walk(src.toPath())) {
                javaFiles = paths
                        .filter(p -> p.toString().endsWith(".java"))
                        .map(Path::toFile)
                        .collect(Collectors.toList());
            }

            if (javaFiles.isEmpty()) {
                throw new Exception(t("В папке src не найдено Java-файлов."));
            }

            log.add(t("Поиск исходных файлов"),
                    t("Найдено Java-файлов: ") + javaFiles.size(), 8);

            // Обычные библиотеки из папки lib
            List<File> libraries = new ArrayList<>();

            if (lib.isDirectory()) {
                try (Stream<Path> paths = Files.list(lib.toPath())) {
                    libraries = paths
                            .filter(p -> p.toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                            .map(Path::toFile)
                            .collect(Collectors.toList());
                }
            }

// Автоматический поиск JDBC-драйверов во всём проекте
            List<File> jdbcDrivers = findProjectJdbcDrivers(root, outputBase);

            for (File driver : jdbcDrivers) {
                boolean alreadyAdded = libraries.stream().anyMatch(existing -> {
                    try {
                        return existing.getCanonicalFile().equals(driver.getCanonicalFile());
                    } catch (IOException ex) {
                        return existing.getAbsolutePath().equals(driver.getAbsolutePath());
                    }
                });

                if (!alreadyAdded) {
                    libraries.add(driver);
                }
            }

            log.add(t("Поиск драйверов"),
                    t("Найдено JDBC-драйверов: ") + jdbcDrivers.size(), 10);

            for (File driver : jdbcDrivers) {
                log.add(t("Поиск драйверов"),
                        "[JDBC] " + driver.getName(), -1);
            }

            List<String> compile = new ArrayList<>();
            compile.add(javac.getAbsolutePath());
            compile.add("-J-Xms128m");
            compile.add("-J-Xmx2g");
            compile.add("-encoding");
            compile.add("UTF-8");
            if (config.debugSymbols) compile.add("-g");
            if (config.compilerWarnings) compile.add("-Xlint:all");
            if (config.parameterNames) compile.add("-parameters");
            if (config.warningsAsErrors) compile.add("-Werror");
            if (config.targetRelease != null && !config.targetRelease.isBlank()
                    && !config.targetRelease.equalsIgnoreCase("Auto")
                    && !config.targetRelease.equalsIgnoreCase("Авто")) {
                compile.add("--release");
                compile.add(config.targetRelease);
            }
            compile.add("-d");
            compile.add(classes.getAbsolutePath());

            if (!libraries.isEmpty()) {
                compile.add("-cp");
                compile.add(libraries.stream()
                        .map(File::getAbsolutePath)
                        .collect(Collectors.joining(File.pathSeparator)));
            }

            for (File javaFile : javaFiles) {
                compile.add(javaFile.getAbsolutePath());
            }

            runCommand(compile, root, log, 12, 32, null);
            if (config.copyResources) {
                int copiedResources = copyProjectResources(src, classes);
                log.add(t("Ресурсы"), t("Скопировано файлов ресурсов: ") + copiedResources, 35);
            }

            log.add(t("Подготовка библиотек"),
                    t("3. Подготовка библиотек..."), 38);

            List<String> classPath = new ArrayList<>();

            Set<String> copiedNames = new HashSet<>();

            for (File library : libraries) {
                String fileName = library.getName();

                if (!copiedNames.add(fileName.toLowerCase(Locale.ROOT))) {
                    throw new Exception(
                            t("Обнаружены JAR-файлы с одинаковым именем: ") + fileName
                                    + t(". Проверь папки проекта.")
                    );
                }

                File destination = new File(libs, fileName);

                Files.copy(
                        library.toPath(),
                        destination.toPath(),
                        StandardCopyOption.REPLACE_EXISTING
                );

                classPath.add("lib/" + fileName.replace(" ", "%20"));
            }

            log.add(t("Подготовка библиотек"),
                    t("Скопировано JAR-библиотек: ") + libraries.size(), 45);

            log.add(t("Создание JAR"),
                    t("4. Создание манифеста и JAR..."), 50);

            Manifest manifest = new Manifest();
            Attributes attributes = manifest.getMainAttributes();

            attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
            attributes.put(Attributes.Name.MAIN_CLASS, mainClass);

            if (!classPath.isEmpty()) {
                attributes.put(Attributes.Name.CLASS_PATH,
                        String.join(" ", classPath));
            }

            File manifestFile = new File(temp, "MANIFEST.MF");

            try (FileOutputStream out = new FileOutputStream(manifestFile)) {
                manifest.write(out);
            }

            File appJar = new File(input, appName + ".jar");

            List<String> jarCommand = Arrays.asList(
                    jarTool.getAbsolutePath(),
                    "--create",
                    "--file", appJar.getAbsolutePath(),
                    "--manifest", manifestFile.getAbsolutePath(),
                    "-C", classes.getAbsolutePath(), "."
            );

            runCommand(jarCommand, root, log, 50, 58, null);

            // Этап 5: создаём автономный образ приложения.
            log.add(t("Создание app-image"),
                    t("5. Создание приложения через jpackage..."), 60);

            List<String> packageCommand = new ArrayList<>(Arrays.asList(
                    jpackage.getAbsolutePath(),
                    "-J-Xms128m",
                    "-J-Xmx2g",
                    "--type", "app-image",
                    "--input", input.getAbsolutePath(),
                    "--main-jar", appJar.getName(),
                    "--main-class", mainClass,
                    "--name", appName,
                    "--app-version", version,
                    "--dest", imageRoot.getAbsolutePath()
            ));

            File appIcon = null;
            if (!config.iconPath.isBlank()) {
                appIcon = new File(config.iconPath);

                if (!appIcon.isFile()) {
                    throw new Exception(
                            t("Файл иконки не найден: ") + appIcon.getAbsolutePath());
                }

                packageCommand.add("--icon");
                packageCommand.add(appIcon.getAbsolutePath());
            }

            Map<String, String> env = new HashMap<>();
            env.put("JDK_JAVA_OPTIONS", "-Xms128m -Xmx2g");

            runCommand(packageCommand, root, log, 60, 82, env);

            File appImage = new File(imageRoot, appName);
            if (!appImage.isDirectory()) {
                throw new Exception(
                        t("jpackage не создал папку приложения: ")
                                + appImage.getAbsolutePath());
            }

            File launcher = new File(appImage, appName + ".exe");
            if (!launcher.isFile()) {
                throw new Exception(
                        t("В app-image не найден EXE приложения: ")
                                + launcher.getAbsolutePath());
            }

            // Этап 6: создаём сценарий Inno Setup.
            log.add(t("Подготовка Inno Setup"),
                    t("6. Подготовка сценария установщика..."), 85);

            File issFile = new File(temp, "VEXJAVA-setup.iss");
            writeInnoScript(
                    issFile, appImage, output, appName,
                    version, launcher.getName(), appIcon,
                    config.allowInstallDirectory, config.askDesktopShortcut);

            // Этап 7: запускаем ISCC.exe.
            log.add(t("Создание установщика"),
                    t("7. Inno Setup создаёт Windows-установщик..."), 89);

            List<String> innoCommand = Arrays.asList(
                    iscc.getAbsolutePath(),
                    issFile.getAbsolutePath()
            );

            runCommand(innoCommand, root, log, 89, 97, null);

            File installer = new File(
                    output, appName + "-" + version + ".exe");

            if (!installer.isFile() || installer.length() == 0) {
                throw new Exception(
                        t("Inno Setup завершился, но установщик не найден: ")
                                + installer.getAbsolutePath());
            }

            lastInstaller = installer;

            log.add(t("Готово"),
                    t("Размер установщика: ") + formatBytes(installer.length()), 100);
            log.add(t("Готово"),
                    t("Файл: ") + installer.getAbsolutePath(), 100);

            return true;
        } finally {
            deleteDirectoryQuietly(temp.toPath());
        }
    }
    private static int copyProjectResources(File sourceRoot, File classesRoot) throws IOException {
        Path source = sourceRoot.toPath().toRealPath();
        Path destination = classesRoot.toPath().toAbsolutePath().normalize();
        int copied = 0;
        try (Stream<Path> paths = Files.walk(source)) {
            for (Path file : (Iterable<Path>) paths.filter(Files::isRegularFile)
                    .filter(path -> !path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".java"))::iterator) {
                Path realFile = file.toRealPath();
                if (!realFile.startsWith(source)) {
                    throw new IOException(t("Ресурс выходит за пределы папки src: ") + file);
                }
                Path relative = source.relativize(file);
                Path output = destination.resolve(relative).normalize();
                if (!output.startsWith(destination)) throw new IOException(t("Некорректный путь ресурса: ") + relative);
                Files.createDirectories(output.getParent());
                Files.copy(realFile, output, StandardCopyOption.REPLACE_EXISTING);
                copied++;
            }
        }
        return copied;
    }

    private static List<File> findProjectJdbcDrivers(
            File projectRoot,
            File outputBase
    ) throws IOException {

        List<File> result = new ArrayList<>();

        Path root = projectRoot.toPath().toRealPath();
        Path output = outputBase.toPath().toAbsolutePath().normalize();

        boolean outputInsideProject = output.startsWith(root);

        Set<String> excludedFolders = Set.of(
                ".git",
                ".idea",
                ".gradle",
                ".vscode",
                "build",
                "out",
                "target",
                "dist",
                "node_modules"
        );

        try (Stream<Path> paths = Files.walk(root)) {

            List<Path> jars = paths
                    .filter(Files::isRegularFile)
                    .filter(path -> {
                        Path relative = root.relativize(path);

                        for (Path part : relative) {
                            if (excludedFolders.contains(
                                    part.toString().toLowerCase(Locale.ROOT))) {
                                return false;
                            }
                        }

                        if (outputInsideProject
                                && path.toAbsolutePath().normalize().startsWith(output)) {
                            return false;
                        }

                        return path.getFileName().toString()
                                .toLowerCase(Locale.ROOT).endsWith(".jar");
                    })
                    .collect(Collectors.toList());

            for (Path jar : jars) {
                String name = jar.getFileName().toString()
                        .toLowerCase(Locale.ROOT);

                boolean isJdbcDriver =
                        name.startsWith("sqlite-jdbc")
                                || name.startsWith("postgresql")
                                || name.startsWith("mysql-connector-j")
                                || name.startsWith("mysql-connector-java");

                if (isJdbcDriver) {
                    result.add(jar.toFile());
                }
            }
        }

        result.sort(Comparator.comparing(
                File::getName,
                String.CASE_INSENSITIVE_ORDER
        ));

        return result;
    }
    private static File findInnoCompiler() {
        return findInnoCompiler(innoField == null ? "" : innoField.getText().trim());
    }

    private static File findInnoCompiler(String configuredPath) {
        return ToolchainManager.findInnoCompiler(configuredPath, appHomePath());
    }

    private static void writeInnoScript(
            File issFile,
            File appImage,
            File output,
            String appName,
            String version,
            String launcherName,
            File appIcon,
            boolean allowInstallDirectory,
            boolean askDesktopShortcut) throws IOException {

        String appId = UUID.nameUUIDFromBytes(
                        ("VEXJAVA-" + appName.toLowerCase(Locale.ROOT))
                                .getBytes(java.nio.charset.StandardCharsets.UTF_8))
                .toString();

        // Создаём изображения фирменного оформления
        File artworkFolder = issFile.getParentFile();
        createInstallerArtwork(artworkFolder);

        File wizardImage = new File(artworkFolder, "vexjava-wizard.bmp");
        File smallImage = new File(artworkFolder, "vexjava-small.bmp");

        StringBuilder script = new StringBuilder();

        script.append("[Setup]\n");
        script.append("AppId={{").append(appId).append("}}\n");
        script.append("AppName=").append(innoValue(appName)).append("\n");
        script.append("AppVersion=").append(innoValue(version)).append("\n");

        script.append("DefaultDirName={localappdata}\\Programs\\")
                .append(appName).append("\n");

        script.append("DefaultGroupName=")
                .append(innoValue(appName)).append("\n");

        script.append("OutputDir=")
                .append(innoValue(output.getAbsolutePath())).append("\n");

        script.append("OutputBaseFilename=")
                .append(innoValue(appName + "-" + version)).append("\n");

        script.append("Compression=lzma2\n");
        script.append("SolidCompression=yes\n");

        // Тёмный современный стиль Inno Setup
        script.append("WizardStyle=modern dark\n");

        // Фирменные изображения VEXJAVA
        script.append("WizardImageFile=")
                .append(innoValue(wizardImage.getAbsolutePath())).append("\n");

        script.append("WizardSmallImageFile=")
                .append(innoValue(smallImage.getAbsolutePath())).append("\n");

        script.append("PrivilegesRequired=lowest\n");

        if (!allowInstallDirectory) {
            script.append("DisableDirPage=yes\n");
        } else {
            script.append("DisableDirPage=no\n");
        }

        if (appIcon != null && appIcon.isFile()) {
            script.append("SetupIconFile=")
                    .append(innoValue(appIcon.getAbsolutePath())).append("\n");

            script.append("UninstallDisplayIcon={app}\\")
                    .append(launcherName).append("\n");
        }

        // Русский язык установщика
        script.append("\n[Languages]\n");
        script.append("Name: \"russian\"; ")
                .append("MessagesFile: \"compiler:Languages\\Russian.isl\"\n");

        // Фирменные тексты
        script.append("\n[Messages]\n");
        script.append("WelcomeLabel1=Добро пожаловать в VEXJAVA\n");
        script.append("WelcomeLabel2=Мастер установки подготовит ")
                .append(appName)
                .append(" к работе на вашем компьютере.%n%n")
                .append("Нажмите Далее, чтобы продолжить.\n");

        script.append("FinishedHeadingLabel=Установка завершена!\n");
        script.append("FinishedLabel=")
                .append(appName)
                .append(" успешно установлен.%n%n")
                .append("Спасибо, что выбрали VEXJAVA BUILD!\n");

        script.append("BeveledLabel=VEXJAVA BUILD\n");

        // Дополнительные задачи
        script.append("\n[Tasks]\n");

        if (askDesktopShortcut) {

            script.append("Name: \"desktopicon\"; ")
                    .append("Description: \"Создать ярлык на рабочем столе\"; ")
                    .append("GroupDescription: \"Дополнительные задачи:\"; ")
                    .append("Flags: unchecked\n");
        }

        // Файлы приложения
        script.append("\n[Files]\n");

        script.append("Source: ")
                .append(innoValue(
                        new File(appImage, "*").getAbsolutePath()))
                .append("; DestDir: \"{app}\"; ")
                .append("Flags: ignoreversion recursesubdirs createallsubdirs\n");

        // Ярлыки
        script.append("\n[Icons]\n");

        script.append("Name: ")
                .append(innoValue("{group}\\" + appName))
                .append("; Filename: ")
                .append(innoValue("{app}\\" + launcherName))
                .append("\n");

        if (askDesktopShortcut) {

            script.append("Name: ")
                    .append(innoValue("{autodesktop}\\" + appName))
                    .append("; Filename: ")
                    .append(innoValue("{app}\\" + launcherName))
                    .append("; Tasks: desktopicon\n");
        }

        Files.writeString(
                issFile.toPath(),
                script.toString(),
                java.nio.charset.StandardCharsets.UTF_8);
    }


    private static String innoValue(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }


    private static void deleteDirectoryQuietly(Path directory) {
        if (directory == null || !Files.exists(directory)) return;
        try (Stream<Path> paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // Best-effort cleanup.
                }
            });
        } catch (IOException ignored) {
            // Best-effort cleanup.
        }
    }

    private static void runCommand(List<String> command, File directory,
                                   BuildLog log, int startProgress,
                                   int endProgress, Map<String, String> environment)
            throws Exception {
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(directory);
        pb.redirectErrorStream(true);
        if (environment != null) pb.environment().putAll(environment);

        Process process = pb.start();
        activeProcess = process;

        try {
            // Batch output to avoid flooding SwingWorker with one event per line.
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                String line;
                StringBuilder batch = new StringBuilder(2048);
                int lines = 0;
                while ((line = reader.readLine()) != null) {
                    if (Thread.currentThread().isInterrupted() || cancelRequested) {
                        destroyProcessTree(process);
                        throw new InterruptedException(t("Сборка остановлена пользователем."));
                    }

                    batch.append(line).append('\n');
                    lines++;

                    if (lines % 10 == 0 || batch.length() >= 4096) {
                        log.add(t("Выполняется"), batch.toString().stripTrailing(), -1);
                        batch.setLength(0);
                    }

                }
                if (!batch.isEmpty()) {
                    log.add(t("Выполняется"), batch.toString().stripTrailing(), -1);
                }
            }

            int exitCode = process.waitFor();
            if (exitCode != 0) {
                throw new Exception(t("Команда завершилась с кодом ") + exitCode
                        + t(". См. журнал выше."));
            }
            log.add(t("Этап завершён"), t("Этап завершён успешно."), endProgress);
        } finally {
            if (process.isAlive()) destroyProcessTree(process);
            if (activeProcess == process) activeProcess = null;
        }
    }

    // -------------------------
    // Progress/time/log helpers
    // -------------------------

    private static void setProgress(int value, String stage) {
        if (progressBar == null) return;
        int safe = Math.max(0, Math.min(100, value));
        progressBar.setValue(safe);
        if (percentLabel != null) percentLabel.setText(safe + "%");
        if (stageLabel != null) {
            stageLabel.setText(stage);
            stageLabel.setForeground(TEXT);
        }
    }

    private static void appendLog(String line) {
        if (logArea == null || line == null || line.isEmpty()) return;
        logArea.append(line + "\n");

        // Keep only the newest ~500 KB of log text.
        int excess = logArea.getDocument().getLength() - 500_000;
        if (excess > 0) {
            try {
                logArea.getDocument().remove(0, excess);
            } catch (javax.swing.text.BadLocationException ignored) {
                // Log trimming must never interrupt a build.
            }
        }
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    private static void updateTimeLabels() {
        if (buildStartedAt == 0) return;
        long elapsed = (System.currentTimeMillis() - buildStartedAt) / 1000;
        elapsedLabel.setText("Прошло: " + formatTime(elapsed));

        int progress = progressBar.getValue();
        if (progress >= 5 && progress < 100) {
            long estimate = Math.max(0, (long) (elapsed * (100.0 - progress) / progress));
            etaLabel.setText("Осталось примерно: " + formatTime(estimate));
        } else {
            etaLabel.setText("Осталось: рассчитывается");
        }
    }

    private static String formatTime(long seconds) {
        return String.format("%02d:%02d", seconds / 60, seconds % 60);
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024 * 1024) return (bytes / 1024) + " KB";
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    // -------------------------
    // Settings/history
    // -------------------------

    private static void saveSettings() {
        if (nameField == null) return;
        settings.setProperty("name", nameField.getText());
        settings.setProperty("version", versionField.getText());
        settings.setProperty("mainClass", mainClassField.getText());
        settings.setProperty("icon", iconField.getText());
        settings.setProperty("output", outputField.getText());
        settings.setProperty("jdk", jdkField.getText());
        settings.setProperty("innoCompiler",
                innoField == null ? "" : innoField.getText());
        if (themeCombo != null) settings.setProperty("theme", String.valueOf(themeCombo.getSelectedItem()));
        settings.setProperty("projects.count", Integer.toString(knownProjects.size()));
        for (int i = 0; i < knownProjects.size(); i++) settings.setProperty("projects." + i, knownProjects.get(i));
        settings.setProperty("separateOutputFolder", Boolean.toString(
                separateOutputFolderCheck != null && separateOutputFolderCheck.isSelected()));
        settings.setProperty("installDirChooser", Boolean.toString(
                installDirChooserCheck != null && installDirChooserCheck.isSelected()));
        settings.setProperty("shortcutPrompt", Boolean.toString(
                shortcutPromptCheck != null && shortcutPromptCheck.isSelected()));
        settings.setProperty("openOutputAfterBuild", Boolean.toString(
                openOutputAfterBuildCheck != null && openOutputAfterBuildCheck.isSelected()));
        if (lastInstaller != null) {
            settings.setProperty("lastInstaller", lastInstaller.getAbsolutePath());
        }
        settings.setProperty("language", currentLanguage);
        settings.setProperty("compilerWarnings", Boolean.toString(compilerWarningsCheck != null && compilerWarningsCheck.isSelected()));
        settings.setProperty("debugSymbols", Boolean.toString(debugSymbolsCheck != null && debugSymbolsCheck.isSelected()));
        settings.setProperty("copyResources", Boolean.toString(copyResourcesCheck != null && copyResourcesCheck.isSelected()));
        settings.setProperty("parameterNames", Boolean.toString(parameterNamesCheck != null && parameterNamesCheck.isSelected()));
        settings.setProperty("warningsAsErrors", Boolean.toString(warningsAsErrorsCheck != null && warningsAsErrorsCheck.isSelected()));
        settings.setProperty("targetRelease", targetReleaseCombo == null ? settings.getProperty("targetRelease", "Auto") : String.valueOf(targetReleaseCombo.getSelectedItem()));
        settings.setProperty("editorFontSize", editorFontSizeCombo == null ? settings.getProperty("editorFontSize", "14") : String.valueOf(editorFontSizeCombo.getSelectedItem()));
        settings.setProperty("editorAutoSave", Boolean.toString(editorAutoSaveCheck != null && editorAutoSaveCheck.isSelected()));
        settings.setProperty("editorLineNumbers", Boolean.toString(editorLineNumbersCheck == null || editorLineNumbersCheck.isSelected()));
        settings.setProperty("app.brand", "VEXJAVA");
        settings.setProperty("history.count", Integer.toString(history.size()));
        for (int i = 0; i < history.size(); i++) {
            settings.setProperty("history." + i, history.get(i));
        }
        if (projectFolder != null) settings.setProperty("project", projectFolder.getAbsolutePath());

        try {
            Files.createDirectories(settingsFile.getParentFile().toPath());
            Path temporary = Files.createTempFile(settingsFile.getParentFile().toPath(),
                    "settings-", ".tmp");
            try {
                try (OutputStream out = Files.newOutputStream(temporary)) {
                    settings.store(out, "VEXJAVA settings");
                }
                try {
                    Files.move(temporary, settingsFile.toPath(),
                            StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ex) {
                    Files.move(temporary, settingsFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException ex) {
            showError(t("Не удалось сохранить настройки: ") + ex.getMessage());
        }
    }

    private static void loadSettings() {
        File source = settingsFile.isFile() ? settingsFile : legacySettingsFile;
        if (!source.isFile()) return;
        try (FileInputStream in = new FileInputStream(source)) {
            settings.load(in);
            currentLanguage = settings.getProperty("language", "ru");
        } catch (IOException ex) {
            System.err.println(t("VEXJAVA: не удалось загрузить настройки: ") + ex.getMessage());
        }
    }

    private static void applySettings() {
        nameField.setText(settings.getProperty("name", ""));
        versionField.setText(settings.getProperty("version", "1.0"));
        mainClassField.setText(settings.getProperty("mainClass", ""));
        iconField.setText(settings.getProperty("icon", ""));
        outputField.setText(settings.getProperty("output",
                System.getProperty("user.home") + File.separator + "Desktop"));
        String detectedJdk = detectJdk();
        String savedJdk = settings.getProperty("jdk", "");
        if (!savedJdk.isBlank() && ToolchainManager.isJdkHome(new File(savedJdk))) detectedJdk = savedJdk;
        jdkField.setText(detectedJdk);
        File detectedInno = findInnoCompiler();
        String detectedInnoPath = detectedInno == null
                ? ""
                : detectedInno.getAbsolutePath();

        String savedInno = settings.getProperty("innoCompiler", "");
        File validInno = ToolchainManager.findInnoCompiler(savedInno, appHomePath());
        innoField.setText(validInno == null ? detectedInnoPath : validInno.getAbsolutePath());
        if (themeCombo != null) themeCombo.setSelectedItem(settings.getProperty("theme", "Violet"));
        knownProjects.clear();
        int projectCount = 0;
        try {
            projectCount = Integer.parseInt(settings.getProperty("projects.count", "0"));
        } catch (NumberFormatException ignored) {
        }
        for (int i = 0; i < Math.min(projectCount, 300); i++) {
            String value = settings.getProperty("projects." + i);
            if (value != null && !knownProjects.contains(value)) knownProjects.add(value);
        }
        separateOutputFolderCheck.setSelected(Boolean.parseBoolean(
                settings.getProperty("separateOutputFolder", "true")));
        installDirChooserCheck.setSelected(Boolean.parseBoolean(
                settings.getProperty("installDirChooser", "true")));
        shortcutPromptCheck.setSelected(Boolean.parseBoolean(
                settings.getProperty("shortcutPrompt", "true")));
        openOutputAfterBuildCheck.setSelected(Boolean.parseBoolean(
                settings.getProperty("openOutputAfterBuild", "true")));
        String lastInstallerPath = settings.getProperty("lastInstaller", "");
        if (!lastInstallerPath.isBlank()) {
            File candidate = new File(lastInstallerPath);
            if (candidate.isFile()) lastInstaller = candidate;
        }

        int historyCount = 0;
        try {
            historyCount = Integer.parseInt(settings.getProperty("history.count", "0"));
        } catch (NumberFormatException ignored) {
        }
        for (int i = 0; i < Math.min(historyCount, 200); i++) {
            String entry = settings.getProperty("history." + i);
            if (entry != null) history.add(entry);
        }

        String saved = settings.getProperty("project", "");
        if (!saved.isBlank()) {
            File folder = new File(saved);
            if (folder.isDirectory()) {
                projectFolder = folder;
                if (projectLabel != null) projectLabel.setText("Выбран проект: " + folder.getAbsolutePath());
                if (mainClassField.getText().isBlank()) {
                    mainClassField.setText(detectMainClass(new File(folder, "src")));
                }
                if (nameField.getText().isBlank()) nameField.setText(folder.getName());
            }
        }
        updateProjectList();
        refreshHistory();
    }

    private static String detectJdk() {
        File detected = ToolchainManager.findJdk(appHomePath());
        return detected == null ? "" : detected.getAbsolutePath();
    }

    private static void refreshHistory() {
        if (historyListModel != null) {
            historyListModel.clear();
            String filter = historySearchField == null ? "" : historySearchField.getText().trim().toLowerCase(Locale.ROOT);
            for (int i = history.size() - 1; i >= 0; i--) {
                String entry = history.get(i);
                if (filter.isEmpty() || entry.toLowerCase(Locale.ROOT).contains(filter)) {
                    historyListModel.addElement(entry);
                }
            }
        }
        if (logArea != null && history.isEmpty() && logArea.getText().isBlank()) {
            logArea.setText("Здесь появится журнал последней сборки. История результатов отображается ниже.");
        }
    }

    private static void openOutputDirectory() {
        File base = outputField == null || outputField.getText().isBlank()
                ? new File(System.getProperty("user.home"), "Desktop")
                : new File(outputField.getText().trim()).getAbsoluteFile();
        File target = base;
        if (separateOutputFolderCheck != null && separateOutputFolderCheck.isSelected()
                && nameField != null && versionField != null
                && !nameField.getText().isBlank() && !versionField.getText().isBlank()) {
            target = new File(base, sanitizeAppName(nameField.getText()) + "-" + versionField.getText().trim());
        }
        if (!target.isDirectory()) target = base;
        openDirectory(target);
    }

    private static void openOutputDirectory(BuildConfig config) {
        File base = new File(config.outputPath).getAbsoluteFile();
        String safeName = sanitizeAppName(config.name);
        File target = config.separateOutput
                ? new File(base, safeName + "-" + config.version)
                : base;
        if (!target.isDirectory()) target = base;
        openDirectory(target);
    }

    private static void openDirectory(File target) {
        if (!Desktop.isDesktopSupported()) {
            showError(t("Открытие папок не поддерживается в этой системе."));
            return;
        }
        try {
            if (target != null && target.isDirectory()) Desktop.getDesktop().open(target);
            else showError(t("Папка результата ещё не создана."));
        } catch (Exception ex) {
            showError(t("Не удалось открыть папку: ") + ex.getMessage());
        }
    }

    private static void openLastInstaller() {
        if (lastInstaller == null || !lastInstaller.isFile()) {
            showError(t("Последний установщик не найден. Сначала выполни сборку."));
            return;
        }
        try {
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(lastInstaller);
            else showError(t("Запуск файла через Windows не поддерживается."));
        } catch (Exception ex) {
            showError(t("Не удалось запустить установщик: ") + ex.getMessage());
        }
    }

    private static void saveBuildLog() {
        if (logArea == null || logArea.getText().isBlank()) {
            showError(t("Журнал пока пуст."));
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(t("Сохранить журнал сборки"));
        chooser.setSelectedFile(new File("VEXJAVA-build-log.txt"));
        if (chooser.showSaveDialog(frame) == JFileChooser.APPROVE_OPTION) {
            try {
                Files.writeString(chooser.getSelectedFile().toPath(), logArea.getText(),
                        java.nio.charset.StandardCharsets.UTF_8);
                JOptionPane.showMessageDialog(frame, t("Журнал сохранён."),
                        "VEXJAVA", JOptionPane.INFORMATION_MESSAGE);
            } catch (IOException ex) {
                showError(t("Не удалось сохранить журнал: ") + ex.getMessage());
            }
        }
    }


    private static void updateMemoryLabel() {
        if (memoryLabel == null) return;
        Runtime runtime = Runtime.getRuntime();
        long used = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
        long max = runtime.maxMemory() / (1024 * 1024);
        memoryLabel.setText("Память VEXJAVA: " + used + t(" МБ / лимит JVM ") + max + t(" МБ"));
    }

    private static void backupSettings() {
        try {
            Files.createDirectories(settingsFile.getParentFile().toPath());
            File backup = new File(settingsFile.getParentFile(),
                    "settings-backup-" + System.currentTimeMillis() + ".properties");
            if (settingsFile.isFile()) Files.copy(settingsFile.toPath(), backup.toPath());
            else {
                saveSettings();
                Files.copy(settingsFile.toPath(), backup.toPath());
            }
            JOptionPane.showMessageDialog(frame, t("Резервная копия создана:\n") + backup.getAbsolutePath(),
                    "VEXJAVA", JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException ex) {
            showError(t("Не удалось создать резервную копию: ") + ex.getMessage());
        }
    }

    private static void saveBuildProfile() {
        String profile = JOptionPane.showInputDialog(frame, t("Название профиля:"), t("Новый профиль"),
                JOptionPane.QUESTION_MESSAGE);
        if (profile == null || profile.isBlank()) return;
        String key = "profile." + profile.trim().replaceAll("[^A-Za-z0-9_-]", "_") + ".";
        settings.setProperty(key + "name", nameField.getText());
        settings.setProperty(key + "version", versionField.getText());
        settings.setProperty(key + "mainClass", mainClassField.getText());
        settings.setProperty(key + "icon", iconField.getText());
        settings.setProperty(key + "output", outputField.getText());
        settings.setProperty(key + "project", projectFolder == null ? "" : projectFolder.getAbsolutePath());
        saveSettings();
        JOptionPane.showMessageDialog(frame, t("Профиль сохранён: ") + profile);
    }

    private static void loadBuildProfile() {
        String profile = JOptionPane.showInputDialog(frame, t("Название сохранённого профиля:"));
        if (profile == null || profile.isBlank()) return;
        String key = "profile." + profile.trim().replaceAll("[^A-Za-z0-9_-]", "_") + ".";
        if (!settings.containsKey(key + "name")) {
            showError(t("Такой профиль не найден."));
            return;
        }
        nameField.setText(settings.getProperty(key + "name", ""));
        versionField.setText(settings.getProperty(key + "version", "1.0"));
        mainClassField.setText(settings.getProperty(key + "mainClass", ""));
        iconField.setText(settings.getProperty(key + "icon", ""));
        outputField.setText(settings.getProperty(key + "output", ""));
        String folder = settings.getProperty(key + "project", "");
        if (!folder.isBlank() && new File(folder).isDirectory()) {
            projectFolder = new File(folder);
            projectLabel.setText("Выбран проект: " + folder);
        }
        saveSettings();
        JOptionPane.showMessageDialog(frame, t("Профиль загружен: ") + profile);
    }

    private static void applyTheme() {
        if (themeCombo == null || frame == null) return;
        String theme = String.valueOf(themeCombo.getSelectedItem());
        Color background = BG;
        Color sidebarColor = SIDEBAR;
        Color panelColor = PANEL;
        Color accent = PURPLE;
        if ("Graphite".equals(theme)) {
            background = new Color(22, 23, 26);
            sidebarColor = new Color(30, 31, 35);
            panelColor = new Color(39, 40, 45);
            accent = new Color(120, 126, 140);
        } else if ("Blue".equals(theme)) {
            background = new Color(15, 20, 30);
            sidebarColor = new Color(21, 29, 43);
            panelColor = new Color(28, 39, 57);
            accent = new Color(65, 135, 235);
        } else if ("Emerald".equals(theme)) {
            background = new Color(15, 22, 21);
            sidebarColor = new Color(21, 31, 29);
            panelColor = new Color(29, 43, 39);
            accent = new Color(55, 160, 120);
        }
        recolor(frame.getContentPane(), background, sidebarColor, panelColor, accent);
        frame.repaint();
    }

    private static void recolor(Component component, Color background, Color sidebarColor,
                                Color panelColor, Color accent) {
        if (component instanceof JPanel) {
            JPanel panel = (JPanel) component;
            Color old = panel.getBackground();

            if (old.equals(SIDEBAR)) {
                panel.setBackground(sidebarColor);
            } else if (old.equals(PANEL)) {
                panel.setBackground(panelColor);
            } else if (old.equals(BG)) {
                panel.setBackground(background);
            }
        }

        if (component instanceof HoverButton) {
            HoverButton button = (HoverButton) component;
            button.setHoverColors(accent, accent.brighter());
        }

        if (component instanceof Container) {
            for (Component child : ((Container) component).getComponents()) {
                recolor(child, background, sidebarColor, panelColor, accent);
            }
        }
    }

    private static void showError(String message) {
        JOptionPane.showMessageDialog(
                frame,
                message,
                "VEXJAVA",
                JOptionPane.ERROR_MESSAGE
        );
    }

    private static void createInstallerArtwork(File folder) throws IOException {
        BufferedImage banner = new BufferedImage(
                164, 314, BufferedImage.TYPE_INT_RGB);

        Graphics2D g = banner.createGraphics();
        try {
            g.setPaint(new GradientPaint(
                    0, 0, new Color(27, 21, 48),
                    164, 314, new Color(12, 14, 25)));
            g.fillRect(0, 0, 164, 314);

            g.setColor(new Color(105, 91, 235, 35));
            g.fillOval(-65, 20, 220, 220);
            g.fillOval(65, 180, 160, 160);

            g.setColor(new Color(105, 91, 235));
            g.fillRoundRect(27, 65, 46, 46, 13, 13);

            g.setColor(Color.WHITE);
            g.setFont(new Font("Arial", Font.BOLD, 29));
            g.drawString("V", 38, 98);

            g.setFont(new Font("Arial", Font.BOLD, 17));
            g.drawString("VEXJAVA", 18, 145);

            g.setColor(new Color(183, 174, 245));
            g.setFont(new Font("Arial", Font.PLAIN, 9));
            g.drawString("BUILD WITHOUT LIMITS", 18, 164);

            g.setColor(new Color(105, 91, 235));
            g.fillRoundRect(18, 190, 48, 3, 3, 3);

            g.setColor(new Color(210, 205, 230));
            g.setFont(new Font("Arial", Font.PLAIN, 10));
            g.drawString("JAVA PROJECT", 18, 220);
            g.drawString("WINDOWS INSTALLER", 18, 237);
        } finally {
            g.dispose();
        }

        File bannerFile = new File(folder, "vexjava-wizard.bmp");
        ImageIO.write(banner, "bmp", bannerFile);

        BufferedImage small = new BufferedImage(
                55, 55, BufferedImage.TYPE_INT_RGB);

        Graphics2D s = small.createGraphics();
        try {
            s.setColor(new Color(27, 21, 48));
            s.fillRect(0, 0, 55, 55);

            s.setColor(new Color(105, 91, 235));
            s.fillRoundRect(5, 5, 45, 45, 12, 12);

            s.setColor(Color.WHITE);
            s.setFont(new Font("Arial", Font.BOLD, 30));
            s.drawString("V", 17, 38);
        } finally {
            s.dispose();
        }

        ImageIO.write(small, "bmp",
                new File(folder, "vexjava-small.bmp"));
    }


    private static void runSelfTests() {
        int passed = 0;
        int failed = 0;
        List<String> failures = new ArrayList<>();
        try {
            assertTest(isValidVersion("1.0"), "version 1.0 accepted"); passed++;
            assertTest(isValidVersion("1.2.3"), "version 1.2.3 accepted"); passed++;
            assertTest(!isValidVersion("v1.0"), "version prefix rejected"); passed++;
            assertTest(!isValidVersion("1..2"), "empty version segment rejected"); passed++;
            assertTest("My_App-1".equals(sanitizeAppName(" My App-1 ")), "application name normalized"); passed++;
            assertTest("Пример_приложения".equals(sanitizeAppName("Пример приложения")), "Unicode application name preserved"); passed++;
            assertTest("_CON".equals(sanitizeAppName("CON")), "reserved Windows filename avoided"); passed++;
            assertTest("".equals(sanitizeAppName(" !!! ")), "invalid-only application name rejected"); passed++;
            assertTest("\"a\"\"b\"".equals(innoValue("a\"b")), "Inno Setup quotes escaped"); passed++;
            assertTest("My project".equals(VexJavaI18n.translate("en", t("Мой проект"))), "English locale resolves UI text"); passed++;
            assertTest("Mans projekts".equals(VexJavaI18n.translate("lv", t("Мой проект"))), "Latvian locale resolves UI text"); passed++;
            assertTest("unknown".equals(VexJavaI18n.translate("en", "unknown")), "unknown translations safely fall back"); passed++;

            Path temp = Files.createTempDirectory("vexjava-selftest-");
            try {
                Path src = Files.createDirectories(temp.resolve("src/app"));
                Files.writeString(src.resolve("Main.java"),
                        "package app;\npublic class Main { public static void main(String[] args) {} }",
                        java.nio.charset.StandardCharsets.UTF_8);
                assertTest("app.Main".equals(detectMainClass(temp.resolve("src").toFile())),
                        "main class detected with package"); passed++;
                Files.writeString(src.resolve("Fake.java"),
                        "class Fake { void main(String[] args) {} }",
                        java.nio.charset.StandardCharsets.UTF_8);
                assertTest("app.Main".equals(detectMainClass(temp.resolve("src").toFile())),
                        "non-static main method ignored"); passed++;
                Files.writeString(src.resolve("CommentOnly.java"),
                        "package app; // public class Fake { public static void main(String[] args) {} }\n"
                                + "class CommentOnly { String example = \"public static void main(String[] args) {}\"; }",
                        java.nio.charset.StandardCharsets.UTF_8);
                assertTest("app.Main".equals(detectMainClass(temp.resolve("src").toFile())),
                        "commented main signature ignored"); passed++;
                Files.delete(src.resolve("Main.java"));
                assertTest("".equals(detectMainClass(temp.resolve("src").toFile())),
                        "main class missing handled"); passed++;

                Path detectedJdkHome = temp.resolve(".vexjava/toolchains/jdk-test");
                Path detectedJdkBin = Files.createDirectories(detectedJdkHome.resolve("bin"));
                String detectedSuffix = ToolchainManager.isWindows() ? ".exe" : "";
                for (String tool : List.of("javac", "jar", "jpackage")) {
                    Files.write(detectedJdkBin.resolve(tool + detectedSuffix), new byte[0]);
                }
                assertTest(detectedJdkHome.toFile().equals(ToolchainManager.findJdk(temp.resolve(".vexjava"))),
                        "VEXJAVA-managed JDK is preferred by auto-detection"); passed++;
                Path fakeInnoRoot = Files.createDirectories(temp.resolve("fake-inno"));
                Path fakeIscc = fakeInnoRoot.resolve("ISCC.exe");
                Files.write(fakeIscc, new byte[]{1, 2, 3});
                assertTest(fakeIscc.toFile().equals(ToolchainManager.findInnoCompiler(fakeInnoRoot.toString(), temp)),
                        "custom Inno Setup path is detected"); passed++;

                Path resourceSource = Files.createDirectories(temp.resolve("resource-src/config"));
                Files.writeString(resourceSource.resolve("app.properties"), "app.mode=test");
                Files.writeString(temp.resolve("resource-src/Resource.java"), "class Resource {} ");
                Path resourceTarget = Files.createDirectories(temp.resolve("resource-classes"));
                int copiedResources = copyProjectResources(temp.resolve("resource-src").toFile(), resourceTarget.toFile());
                assertTest(copiedResources == 1 && Files.readString(resourceTarget.resolve("config/app.properties")).contains("app.mode=test"),
                        "project resources are copied while Java sources are excluded"); passed++;
                boolean symlinkSupported = false;
                boolean rejectedExternalResource = false;
                try {
                    Path outsideResource = Files.writeString(temp.resolve("outside-resource.properties"), "secret=outside");
                    Files.createSymbolicLink(temp.resolve("resource-src/external.properties"), outsideResource);
                    symlinkSupported = true;
                    try {
                        copyProjectResources(temp.resolve("resource-src").toFile(), resourceTarget.toFile());
                    } catch (IOException expected) {
                        rejectedExternalResource = true;
                    }
                } catch (UnsupportedOperationException | SecurityException | IOException ignored) {
                    // Some Windows setups disable creating symbolic links for ordinary users.
                }
                if (symlinkSupported) {
                    assertTest(rejectedExternalResource,
                            "resource copier rejects symbolic links escaping src when supported"); passed++;
                } else {
                    System.out.println("[SKIP] symbolic-link escape test: symlink creation is not permitted");
                }

                Path jdkBin = Files.createDirectories(temp.resolve("fake-jdk/bin"));
                for (String tool : List.of("javac.exe", "jar.exe", "jpackage.exe")) {
                    Files.write(jdkBin.resolve(tool), new byte[0]);
                }
                Path fakeInno = temp.resolve("ISCC.exe");
                Files.write(fakeInno, new byte[0]);
                BuildConfig validConfig = new BuildConfig(temp.toFile(), "Demo App", "1.2.3",
                        "demo.Main", "", temp.resolve("output").toString(),
                        temp.resolve("fake-jdk").toString(), fakeInno.toString(),
                        true, true, true, false, true, true, true, false, false, "Auto");
                assertTest(validateBuildConfig(validConfig).isEmpty(),
                        "complete build configuration accepted"); passed++;
                BuildConfig invalidConfig = new BuildConfig(temp.toFile(), "Demo App", "1..2",
                        "demo.Main", "", temp.resolve("output").toString(),
                        temp.resolve("fake-jdk").toString(), fakeInno.toString(),
                        true, true, true, false, true, true, true, false, false, "Auto");
                assertTest(!validateBuildConfig(invalidConfig).isEmpty(),
                        "invalid build configuration rejected"); passed++;
            } finally {
                deleteDirectoryQuietly(temp);
            }
        } catch (Throwable ex) {
            failed++;
            failures.add(ex.getMessage() == null ? ex.toString() : ex.getMessage());
        }
        System.out.println("VEXJAVA SELF-TESTS: " + passed + " passed, " + failed + " failed");
        for (String failure : failures) System.err.println("FAIL: " + failure);
        if (failed > 0) System.exit(1);
    }

    private static void assertTest(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        System.out.println("[PASS] " + name);
    }

}