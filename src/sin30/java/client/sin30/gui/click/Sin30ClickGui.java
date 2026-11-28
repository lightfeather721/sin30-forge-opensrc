package client.sin30.gui.click;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import client.sin30.Sin30Client;
import client.sin30.modules.impl.render.ClickGui;
import client.sin30.render.Renderer;
import client.sin30.modules.Category;
import client.sin30.modules.Module;
import client.sin30.manager.ModuleManager;
import client.sin30.gui.panel.PanelClickGui;
import client.sin30.account.AccountService;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * "FA" ClickGUI: a flat charcoal window in the style of sin30.win. Categories are the tabs,
 * the sidebar toggles modules and expands or collapses their settings. A separate player Preview sits beside the
 * compact main panel. The footer holds search on the left and configuration controls on the right.
 *
 * <p>Everything is laid out in design units and drawn under one scale, so the window keeps its
 * proportions on any GUI scale; the ClickGui "FA Scale" option resizes it as a whole.
 */
public final class Sin30ClickGui extends Screen {
    public static final int OPEN_KEY = 344;
    private static final float TAB_H = 20.5f;
    private static final float TAB_PAD = 6.0f;
    private static final float TAB_ICON = 12.0f;
    private static final float TAB_GAP = 4.0f;
    private static final float SIDE_ITEM_H = 19.0f;
    private static final float SEARCH_W = 150.0f;
    private static final float GRIP = 9.0f;
    private static final float COLLAPSED_W = 190.0f;
    /** Depth of the soft shade the header casts down and the footer casts up. */
    private static final float SHADE = 6.0f;

    // Layout survives reopening (position as screen ratio, size in design units).
    private static float ratioX = Float.NaN, ratioY = Float.NaN, savedW = Float.NaN, savedH = Float.NaN;
    private static Category savedCategory = Category.COMBAT;

    private final UiContext ctx = new UiContext(this);
    private final CanvasUiDraw canvasDraw = new CanvasUiDraw();
    private final UiPreviewCard preview = new UiPreviewCard();
    private final Map<Category, List<UiGroup>> groups = new HashMap<>();
    private final Map<Category, View> views = new HashMap<>();
    private final View searchView = new View();
    private List<Category> categories = List.of();
    private Category category = savedCategory;
    private Category displayedCategory = category;
    private float categoryAlpha = 1.0f, categoryOffset;
    private float categoryFromAlpha = 1.0f, categoryFromOffset, categoryElapsed;
    private int categoryDirection = 1;
    private boolean modulesLoaded;
    private int moduleSignature;

    /** GUI pixels per design unit, and the screen size in design units. */
    private float scale = 1.0f, sw, sh;
    private float wx, wy, ww, wh;
    private boolean placed;
    private boolean mouseDown;
    private boolean open = true;
    private boolean closing;
    /** 0 is fully hidden, 1 is fully visible; reversing this value keeps interruption seamless. */
    private final UiMotion windowProgress = new UiMotion(0.0f);
    private boolean closeFinalized;
    private final UiMotion tabX = new UiMotion(Float.NaN);
    private final UiMotion dockedTabX = new UiMotion(0.0f);
    private final UiMotion dockedTabY = new UiMotion(0.0f);
    private final UiMotion tabW = new UiMotion(0.0f);
    private final UiMotion contentFade = new UiMotion(1.0f);
    private final UiMotion settingsProgress = new UiMotion(1.0f);
    private final UiMotion searchOpen = new UiMotion(0.0f);
    private final UiMotion toastAlpha = new UiMotion(0.0f);
    private final UiMotion scrollbar = new UiMotion(0.0f);
    private final UiMotion themeHover = new UiMotion(0);
    private final UiMotion accountHover = new UiMotion(0);
    private final UiMotion accountVisibility = new UiMotion(1.0f);
    private final UiMotion accountDetailsProgress = new UiMotion(0);
    /** Footer actions: search and the named configuration menu. */
    private final UiMotion[] footerHover = {new UiMotion(0), new UiMotion(0)};
    private final Map<Category, UiMotion> tabHover = new HashMap<>();

    private final List<UiPopup> popups = new ArrayList<>();
    private Object suppressedOwner;
    private UiKeySink focus;
    private final UiTextInput search = new UiTextInput(48);
    private boolean searchActive;
    private boolean accountExpanded;
    private String query = "";
    private boolean languageChinese;
    private String toast = "";
    private long toastAt;

    private int drag; // 0 none, 1 move, 2 resize
    private float dragOffsetX, dragOffsetY, startW, startH, startX, startY;
    private long lastNanos;
    private String layoutKey = "";

    private final UiKeySink searchSink = new UiKeySink() {
        @Override
        public boolean keyPressed(int key, int modifiers) {
            return search.keyPressed(key, modifiers);
        }

        @Override
        public boolean charTyped(char character) {
            return search.charTyped(character);
        }
    };

    private static final class View {
        float scroll;
        final UiMotion scrollMotion = new UiMotion(0.0f);
        float sideScroll;
        final UiMotion sideScrollMotion = new UiMotion(0.0f);
        Module selected;
        boolean settingsOpen = true;
        List<UiGroup> shown = List.of();
        float maxScroll;
    }

    public Sin30ClickGui() {
        super(Component.literal("sin30clickgui"));
        search.onChange(this::setQuery)
                .onSubmit(text -> focus(null))
                .onCancel(() -> {
                    if (search.text().isEmpty()) closeSearch();
                    else {
                        search.set("");
                        setQuery("");
                    }
                });
    }

    /** Compatibility constructor retained for the sin30 test harness. */
    public Sin30ClickGui(ModuleManager ignored) {
        this();
    }

    /** Keeps the imported screen controllable by the sin30 module and keyboard hook. */
    public void requestOpen() {
        closing = false;
        open = true;
        closeFinalized = false;
        ClickGui module = clickGuiModule();
        if (module != null && !module.isEnabled()) module.setEnabled(true);
    }

    public void requestClose() {
        if (closing) return;
        onClose();
    }

    public boolean isClosing() {
        return closing;
    }

    public void toggleRequested() {
        if (open && !closing) requestClose(); else requestOpen();
    }

    // ── Persistence ──────────────────────────────────────────────────────────

    public static boolean hasLayout() {
        return Float.isFinite(ratioX) && Float.isFinite(ratioY) && Float.isFinite(savedW) && Float.isFinite(savedH);
    }

    public static float ratioX() { return ratioX; }
    public static float ratioY() { return ratioY; }
    public static float savedWidth() { return savedW; }
    public static float savedHeight() { return savedH; }
    public static String savedCategory() { return savedCategory.name(); }
    public static boolean isLightMode() { return UiTheme.light(); }
    public static void setLightMode(boolean light) { UiTheme.mode(light, false); }

    public static void setLayout(float x, float y, float width, float height) {
        ratioX = x;
        ratioY = y;
        savedW = width;
        savedH = height;
    }

    public static void resetLayout() {
        setLayout(Float.NaN, Float.NaN, Float.NaN, Float.NaN);
        savedCategory = Category.RENDER;
    }

    /** Centre the capture around the window, even beyond the former flat-screen bounds. */
    public float panelCaptureX(float width) { return (wx + totalWidth() * .5f) * scale - width * .5f; }
    public float panelCaptureY(float height) { return (wy + wh * .5f) * scale - height * .5f; }

    private boolean panelMode() {
        ClickGui module = clickGuiModule();
        return module != null && module.isThirdPerson();
    }

    public static void setSavedCategory(String name) {
        for (Category value : Category.values()) if (value.name().equalsIgnoreCase(name)) savedCategory = value;
    }

    public void saveLayout() {
        if (sw > 0 && sh > 0) {
            ratioX = wx / sw;
            ratioY = wy / sh;
        }
        savedW = ww;
        savedH = wh;
        savedCategory = category;
        if (Sin30Client.instance != null) {
            View stateView = view();
            String selected = !stateView.settingsOpen || stateView.selected == null ? "" : stateView.selected.getName();
            Sin30Client.instance.getConfigManager().setClickGuiState(
                    new client.sin30.manager.RuntimeConfig.ClickGuiState(category.name(), selected,
                            Math.round(stateView.sideScroll), Math.round(stateView.scroll)));
            Sin30Client.instance.getConfigManager().saveAll();
        }
    }

    // ── Lifecycle ────────────────────────────────────────────────────────────

    @Override
    protected void init() {
        if (Sin30Client.instance != null) {
            setSavedCategory(Sin30Client.instance.getConfigManager().getClickGuiState().category());
            category = savedCategory;
        }
        open = true;
        closing = false;
        syncModules();
        languageChinese = ClickGuiLanguage.chinese();
        updateScale();
        boolean migrate = hasLayout() && (savedW > UiTheme.MAX_W || savedH > UiTheme.MAX_H);
        if (hasLayout() && !migrate) {
            ww = clamp(savedW, UiTheme.MIN_W, UiTheme.MAX_W);
            wh = clamp(savedH, UiTheme.MIN_H, UiTheme.MAX_H);
            wx = ratioX * sw;
            wy = ratioY * sh;
        } else {
            ww = UiTheme.DEFAULT_W;
            wh = UiTheme.DEFAULT_H;
            wx = (sw - totalWidth()) * 0.5f;
            wy = (sh - wh) * 0.5f;
        }
        fitWindow();
        if (Sin30Client.instance != null) {
            var saved = Sin30Client.instance.getConfigManager().getClickGuiState();
            view().settingsOpen = !saved.selectedModule().isEmpty();
            for (UiGroup group : currentGroups()) if (group.module.getName().equals(saved.selectedModule())) {
                view().selected = group.module;
                view().scroll = Math.max(0, saved.settingsScroll());
                view().sideScroll = Math.max(0, saved.listScroll());
                break;
            }
        }
        settingsProgress.snap(view().settingsOpen && !currentGroups().isEmpty() ? 1 : 0);
        resetCategoryTransition();
        placed = true;
        layoutKey = "";
    }

    /**
     * The design targets a 960x540 GUI; smaller screens shrink the whole window and the FA Scale
     * option multiplies on top. A changed scale keeps the window centered where it was.
     */
    private void updateScale() {
        if (width <= 0 || height <= 0) return;
        float fit = Math.min(1.0f, Math.min((width - 16.0f)
                / (UiTheme.DEFAULT_W + UiTheme.PREVIEW_GAP + UiTheme.PREVIEW_W), (height - 16.0f) / UiTheme.DEFAULT_H));
        float next = Math.max(0.1f, fit * userScale());
        if (next == scale && sw == width / next && sh == height / next) {
            if (placed) keepOnScreen();
            return;
        }
        if (placed) {
            float centerX = (wx + totalWidth() * 0.5f) * scale, centerY = (wy + wh * 0.5f) * scale;
            wx = centerX / next - totalWidth() * 0.5f;
            wy = centerY / next - wh * 0.5f;
        }
        scale = next;
        sw = width / scale;
        sh = height / scale;
        if (placed) fitWindow();
    }

    private static float userScale() {
        return 1.0f;
    }

    private static ClickGui clickGuiModule() {
        return ClickGui.INSTANCE;
    }

    private void syncModules() {
        if (Sin30Client.instance == null) return;
        List<Module> current = Sin30Client.instance.getModuleManager().getModules();
        if (modulesLoaded && moduleSignature == moduleSignature(current)) return;
        loadModules(current);
        modulesLoaded = true;
    }

    void loadModules(List<Module> visible) {
        groups.clear();
        List<Category> available = new ArrayList<>();
        for (Category value : Category.values()) {
            List<UiGroup> list = new ArrayList<>();
            for (Module module : visible) {
                if (module.getCategory() == value && !module.isHidden()) list.add(new UiGroup(module));
            }
            groups.put(value, list);
            views.computeIfAbsent(value, ignored -> new View());
            tabHover.computeIfAbsent(value, ignored -> new UiMotion(0.0f));
            available.add(value);
        }
        categories = List.copyOf(available);
        moduleSignature = moduleSignature(visible);
        if (!categories.contains(category)) category = categories.isEmpty() ? Category.COMBAT : categories.get(0);
        layoutKey = "";
        if (!query.isEmpty()) setQuery(query);
    }

    private static int moduleSignature(List<Module> modules) {
        int hash = 1;
        for (Module module : modules) {
            hash = 31 * hash + module.getName().hashCode();
            hash = 31 * hash + System.identityHashCode(module);
        }
        return hash;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        open = false;
        closing = true;
        releaseInput();
        // Finish the chosen palette when handing off to an editor or back to gameplay.
        UiTheme.mode(UiTheme.light(), false);
        super.removed();
    }

    @Override
    public void onClose() {
        if (closing) return;
        closing = true;
        open = false;
        closeFinalized = false;
        releaseInput();
        saveLayout();
        ClickGui module = clickGuiModule();
        if (module != null && module.isEnabled()) module.setEnabled(false);
    }

    void switchToLiquid() {
        saveLayout();
    }

    /** The closing screen remains mounted for animation, but owns no widget input. */
    private void releaseInput() {
        focus(null);
        mouseDown = false;
        drag = 0;
        suppressedOwner = null;
        for (UiPopup popup : popups) popup.mouseReleased();
        closeAllPopups();
        for (List<UiGroup> list : groups.values()) for (UiGroup group : list) group.mouseReleased();
        preview.mouseReleased();
        setDragging(false);
    }

    private boolean acceptsInput() { return open && !closing; }

    // ── Services for widgets ─────────────────────────────────────────────────

    boolean isPopupOpen(Object owner) {
        for (UiPopup popup : popups) if (popup.owner() == owner && !popup.closing()) return true;
        return false;
    }

    /** Opens a popup for {@code owner}, or closes it if it is already open. */
    void togglePopup(Object owner, Supplier<UiPopup> factory, float ax, float ay, float aw, float ah, boolean beside) {
        if (owner == suppressedOwner) return;
        for (UiPopup popup : popups) {
            if (popup.owner() == owner && !popup.closing()) {
                closeFrom(popups.indexOf(popup));
                return;
            }
        }
        UiPopup popup = factory.get();
        float left = panelMode() ? wx + (totalWidth() - sw) * .5f : 0;
        float top = panelMode() ? wy + (wh - sh) * .5f : 0;
        if (beside) popup.placeBeside(ax, ay, aw, ah, left, top, left + sw, top + sh);
        else if (ay >= wy + wh - UiTheme.FOOTER_H - 1.0f) popup.placeAbove(ax, ay, left, top, left + sw, top + sh);
        else popup.place(ax, ay, aw, ah, left, top, left + sw, top + sh);
        popups.add(popup);
    }

    private void closeFrom(int index) {
        for (int i = popups.size() - 1; i >= index; i--) popups.get(i).close();
    }

    private void closeAllPopups() {
        closeFrom(0);
    }

    public boolean isTextInputActive() { return focus != null; }

    void focus(UiKeySink sink) {
        if (focus == sink) return;
        UiKeySink previous = focus;
        focus = sink;
        if (previous != null) previous.focusLost();
    }

    void toast(String message) {
        toast = message;
        toastAt = System.currentTimeMillis();
    }

    // ── Rendering ────────────────────────────────────────────────────────────

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (!PanelClickGui.render(this, graphics, mouseX, mouseY, partialTick)) {
            renderFlat(graphics, mouseX, mouseY, partialTick);
        }
    }

    /** Original widgets and layout, also used when rendering into the panel texture. */
    public void renderFlat(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        long now = System.nanoTime();
        float dt = lastNanos == 0L ? 1.0f / 60.0f : Math.min(0.1f, (now - lastNanos) / 1.0e9f);
        lastNanos = now;
        syncModules();
        // Rescaling under a held button would move the slider being dragged; wait for release.
        if (!mouseDown) updateScale();
        float mx = mouseX / scale, my = mouseY / scale;
        Renderer.render(graphics, canvas -> {
            canvasDraw.begin(canvas, graphics, scale == 1.0f);
            try (var scaled = canvasDraw.push()) {
                canvasDraw.translate(-PanelClickGui.captureOffsetX(), -PanelClickGui.captureOffsetY());
                canvasDraw.scale(scale);
                drawFrame(canvasDraw, mx, my, dt);
            }
        });
    }

    void drawFrame(UiDraw draw, float mouseX, float mouseY, float dt) {
        UiTheme.advance(dt);
        float rawProgress = windowProgress.toward(open && !closing ? 1.0f : 0.0f, dt, 12.0f);
        float progress = rawProgress * rawProgress * (3.0f - 2.0f * rawProgress);
        if (closing && progress <= 1.0f / 255.0f) {
            windowProgress.snap(0.0f);
            if (!closeFinalized && minecraft != null && minecraft.screen == this) {
                closeFinalized = true;
                // Finish only after the last closing frame has been submitted.
                super.onClose();
            }
            return;
        }
        draw.preparePanels();
        ctx.draw = draw;
        ctx.dt = dt;
        popups.removeIf(UiPopup::finished);
        boolean currentChinese = ClickGuiLanguage.chinese();
        if (currentChinese != languageChinese) {
            languageChinese = currentChinese;
            if (!query.isEmpty()) setQuery(query);
            layoutKey = "";
        }
        ctx.mouseX = mouseX;
        ctx.mouseY = mouseY;
        advanceCategoryTransition(dt);
        activeModule(view(), currentGroups());
        settingsProgress.toward(view().settingsOpen && !currentGroups().isEmpty() ? 1 : 0, dt, 18.0f);
        ctx.hoverEnabled = acceptsInput() && progress > 0.98f && topPopupAt(mouseX, mouseY) == null && drag == 0;
        try (var animated = draw.push()) {
            float centerX = wx + totalWidth() * 0.5f, centerY = wy + wh * 0.5f;
            float scaleFactor = 0.94f + 0.06f * progress;
            draw.translate(centerX, centerY);
            draw.scale(scaleFactor);
            draw.translate(-centerX, -centerY);
            draw.opacity(progress);
            drawWindow();
            for (int i = 0; i < popups.size(); i++) {
                UiPopup popup = popups.get(i);
                ctx.hoverEnabled = progress > 0.98f && popup.contains(mouseX, mouseY)
                        && topPopupAt(mouseX, mouseY) == popup;
                popup.render(ctx);
            }
        }
    }

    private void drawWindow() {
        UiDraw draw = ctx.draw;
        float width = panelWidth();
        draw.shadow(wx, wy, width, wh, UiTheme.RADIUS, 16.0f, UiTheme.SHADOW);
        draw.panel(wx, wy, width, wh, UiTheme.RADIUS, UiTheme.WINDOW, 1);
        // Keep panel frost, tabs and Preview stationary while the category body changes.
        View displayedView = query.isEmpty() ? views.get(displayedCategory) : searchView;
        List<UiGroup> displayedGroups = query.isEmpty() ? groups.getOrDefault(displayedCategory, List.of()) : searchView.shown;
        boolean hoverEnabled = ctx.hoverEnabled;
        ctx.hoverEnabled &= !categoryTransitioning();
        try (var clip = draw.clip(wx, contentY(), width, contentH()); var body = draw.push()) {
            draw.translate(categoryOffset, 0);
            draw.opacity(categoryAlpha);
            drawSidebar(displayedView, displayedGroups);
            drawContent(displayedView, boxes(displayedView, displayedGroups));
        }
        ctx.hoverEnabled = hoverEnabled;
        drawHeader();
        drawFooter();
        drawDetachedPreview();
    }

    /** Reserve the expanded width so opening settings never pushes Preview off screen. */
    private float totalWidth() { return ww + UiTheme.PREVIEW_GAP + UiTheme.PREVIEW_W; }

    private float collapsedWidth() {
        return Math.min(ww, COLLAPSED_W);
    }

    private float panelWidth() {
        return collapsedWidth() + (ww - collapsedWidth()) * settingsProgress.value();
    }

    private float sidebarWidth() {
        return collapsedWidth() + (UiTheme.SIDEBAR_W - collapsedWidth()) * settingsProgress.value();
    }

    private float visibleContentWidth() { return Math.max(0, panelWidth() - sidebarWidth()); }

    private void drawDetachedPreview() {
        float px = wx + panelWidth() + UiTheme.PREVIEW_GAP;
        float py = wy + (wh - UiPreviewCard.HEIGHT) * 0.5f;
        preview.place(0, 0, true);
        try (var clip = ctx.draw.clip(px - 1, py - 8, UiTheme.PREVIEW_W + 2, UiPreviewCard.HEIGHT + 10)) {
            preview.render(ctx, px, py, UiTheme.PREVIEW_W, py, py + UiPreviewCard.HEIGHT, 1);
        }
    }

    private float logoRight() {
        return wx + 16.0f + UiTheme.logo().width(Sin30Client.CLIENT_NAME.toUpperCase(Locale.ROOT) + "°");
    }

    private float[] headerTabBounds(int index, boolean iconsOnly) {
        UiFont font = UiTheme.tab();
        float x = Math.max(wx + 103.0f, logoRight() + 14.0f);
        for (int i = 0; i <= index; i++) {
            Category value = categories.get(i);
            float labelW = iconsOnly ? 0.0f : TAB_GAP + font.width(value.displayName.toUpperCase(Locale.ROOT));
            // Eight categories still need one horizontal row in the collapsed panel.
            // Tight icon tabs retain the same 12px glyph and leave a 2px trailing inset.
            float w = iconsOnly ? 20.0f : TAB_PAD + TAB_ICON + labelW + TAB_PAD;
            if (i == index) return new float[]{x, wy + (UiTheme.HEADER_H - TAB_H) * 0.5f, w, TAB_H};
            x += w + 2.0f;
        }
        return new float[]{x, wy, 0, TAB_H};
    }

    private float[] dockedTabBounds(int index, boolean iconsOnly) {
        float x = wx + 9.0f, y = contentY() + 5.0f;
        for (int i = 0; i <= index; i++) {
            float w = headerTabBounds(i, iconsOnly)[2];
            if (i == index) return new float[]{x, y, w, TAB_H};
            x += w + 2.0f;
        }
        return new float[]{x, y, 0, TAB_H};
    }

    /** Drawing and input share the same live bounds throughout the settings transition. */
    private float[] tabBounds(int index, boolean iconsOnly) {
        float[] header = headerTabBounds(index, iconsOnly), docked = dockedTabBounds(index, iconsOnly);
        float progress = settingsProgress.value();
        return new float[]{docked[0] + (header[0] - docked[0]) * progress,
                docked[1] + (header[1] - docked[1]) * progress, header[2], TAB_H};
    }

    private boolean tabsIconsOnly() {
        if (categories.isEmpty()) return false;
        float[] last = headerTabBounds(categories.size() - 1, false);
        return last[0] + last[2] > wx + ww - 124.0f;
    }

    private float[] themeBounds() {
        return new float[]{wx + panelWidth() - 32, wy + (UiTheme.HEADER_H - 22) / 2, 22, 22};
    }

    private float[] accountBounds() {
        float[] theme = themeBounds();
        return new float[]{theme[0] - 128, theme[1], 122, 22};
    }

    private float[] accountDetailsBounds() {
        float[] account = accountBounds();
        return new float[]{account[0] - 92, wy + UiTheme.HEADER_H + 6, 180, 58};
    }

    private static String accountTier(AccountService.AccountSnapshot snapshot) {
        if (!snapshot.authenticated) return "Guest";
        if ("管理员".equals(snapshot.category) || "admin".equalsIgnoreCase(snapshot.role)) return "Admin";
        if ("内部".equals(snapshot.category)) return "Plus";
        if ("公益".equals(snapshot.category) || "public".equalsIgnoreCase(snapshot.category)) return "Free";
        return snapshot.category == null || snapshot.category.isBlank() ? "Guest" : snapshot.category;
    }

    private static String accountLabel(AccountService.AccountSnapshot snapshot) {
        String name = snapshot.authenticated && snapshot.username != null && !snapshot.username.isBlank()
                ? snapshot.username : ClickGuiLanguage.text("Guest");
        return "[" + ClickGuiLanguage.text(accountTier(snapshot)) + "] " + name;
    }

    private void drawAccountCard() {
        UiDraw draw = ctx.draw;
        AccountService.AccountSnapshot snapshot = AccountService.snapshot();
        float[] b = accountBounds();
        // The collapsed panel has no room for the account label beside the logo.
        // Fade and slide the complete account control with the same settings transition;
        // the reverse path restores it through the same motion instead of popping in.
        float panelProgress = settingsProgress.value();
        float visibilityTarget = clamp((panelProgress - 0.18f) / 0.82f, 0.0f, 1.0f);
        float visibility = accountVisibility.toward(visibilityTarget, ctx.dt, 20.0f);
        float detailTarget = accountExpanded && visibility > 0.01f ? 1.0f : 0.0f;
        float detailProgress = accountDetailsProgress.toward(detailTarget, ctx.dt, 14);
        if (visibility <= 0.01f) return;
        try (var scope = draw.push()) {
            draw.opacity(visibility);
            float slide = (1.0f - visibility) * 10.0f;
            draw.translate(slide, 0.0f);
            float hover = accountHover.toward(ctx.hovered(b[0], b[1], b[2], b[3]) || accountExpanded ? 1 : 0, ctx.dt, 16);
        int background = UiTheme.mix(UiTheme.FIELD, UiTheme.FIELD_HOVER, hover);
        int tierColor = snapshot.authenticated ? UiTheme.ACCENT : UiTheme.MUTED;
        draw.rect(b[0], b[1], b[2], b[3], UiTheme.RADIUS, background);
        draw.icon(UiTheme.I_PLAYER, b[0] + 11, b[1] + 11, 10, tierColor);
        draw.textMid(UiTheme.fit(accountLabel(snapshot), UiTheme.small(), b[2] - 29), b[0] + 19, b[1] + 11,
                UiTheme.small(), UiTheme.LABEL);
        draw.icon(detailProgress > .5f ? UiTheme.I_CHEVRON_UP : UiTheme.I_CHEVRON_DOWN,
                b[0] + b[2] - 9, b[1] + 11, 8, UiTheme.ICON);

        if (detailProgress <= .01f) return;
        float[] d = accountDetailsBounds();
        float h = d[3] * detailProgress;
        draw.shadow(d[0], d[1], d[2], h, UiTheme.RADIUS, 10, UiTheme.alpha(UiTheme.SHADOW, detailProgress));
        draw.panel(d[0], d[1], d[2], h, UiTheme.RADIUS, UiTheme.POPUP, detailProgress);
        draw.outline(d[0], d[1], d[2], h, UiTheme.RADIUS, 0.6f, UiTheme.alpha(UiTheme.POPUP_BORDER, detailProgress));
        try (var detailScope = draw.push()) {
            draw.opacity(detailProgress);
            draw.textMid(UiTheme.fit(accountLabel(snapshot), UiTheme.title(), 148), d[0] + 10, d[1] + 14,
                    UiTheme.title(), UiTheme.TITLE);
            draw.textMid("QQ  " + value(snapshot.qq), d[0] + 10, d[1] + 38, UiTheme.small(), UiTheme.LABEL);
        }
        }
    }

    private static String value(String text) {
        return text == null || text.isBlank() ? "未返回" : text;
    }

    private void drawThemeToggle() {
        UiDraw draw = ctx.draw;
        float[] b = themeBounds();
        float hover = themeHover.toward(ctx.hovered(b[0], b[1], b[2], b[3]) ? 1 : 0, ctx.dt, 16);
        int background = UiTheme.mix(UiTheme.FIELD, UiTheme.FIELD_HOVER, hover);
        int color = UiTheme.mix(UiTheme.ICON_HOVER, UiTheme.ACCENT, hover);
        draw.rect(b[0], b[1], b[2], b[3], UiTheme.RADIUS, background);
        try (var scope = draw.push()) {
            draw.translate(b[0] + 11, b[1] + 11);
            // Shrink through the symbol change; rapid reversals keep the current palette and size.
            draw.scale(.55f + .45f * Math.abs(1 - 2 * UiTheme.lightness()));
            if (UiTheme.lightness() < .5f) {
                draw.outline(-3, -3, 6, 6, 3, 1, color);
                for (int i = 0; i < 8; i++) {
                    double angle = i * Math.PI / 4;
                    float x = (float)Math.cos(angle) * 5.5f, y = (float)Math.sin(angle) * 5.5f;
                    draw.rect(x - .65f, y - .65f, 1.3f, 1.3f, .65f, color);
                }
            } else {
                draw.rect(-4.5f, -4.5f, 9, 9, 4.5f, color);
                draw.rect(-1.5f, -6, 9, 9, 4.5f, background);
            }
        }
    }

    private void drawHeader() {
        UiDraw draw = ctx.draw;
        float h = UiTheme.HEADER_H;
        float width = panelWidth();
        // The header darkens slightly toward the top and casts a soft shade onto the content.
        draw.vertical(wx, wy + h, width, SHADE, UiTheme.SHADE, 0x00000000);
        draw.rect(wx, wy, width, UiTheme.RADIUS * 2.0f, UiTheme.RADIUS, UiTheme.HEADER_TOP);
        draw.vertical(wx, wy + UiTheme.RADIUS, width, h - UiTheme.RADIUS, UiTheme.mix(UiTheme.HEADER_TOP, UiTheme.HEADER, 0.1f),
                UiTheme.HEADER);
        draw.rect(wx, wy + h - 0.5f, width, 0.5f, UiTheme.DIVIDER);
        float mid = wy + h * 0.5f;
        draw.textMid(Sin30Client.CLIENT_NAME.toUpperCase(Locale.ROOT) + "°", wx + 16.0f, mid + 0.5f, UiTheme.logo(), UiTheme.LOGO);

        boolean iconsOnly = tabsIconsOnly();
        UiFont font = UiTheme.tab();
        int activeIndex = categories.indexOf(category);
        if (activeIndex >= 0 && query.isEmpty()) {
            float[] header = headerTabBounds(activeIndex, iconsOnly), docked = dockedTabBounds(activeIndex, iconsOnly);
            float relX = header[0] - wx, dockX = docked[0] - wx, dockY = docked[1] - wy;
            if (Float.isNaN(tabX.value())) {
                tabX.snap(relX);
                dockedTabX.snap(dockX);
                dockedTabY.snap(dockY);
                tabW.snap(header[2]);
            }
            // Smooth category changes at each endpoint; docking adds no second animation delay.
            float hx = tabX.toward(relX, ctx.dt, 18.0f);
            float dx = dockedTabX.toward(dockX, ctx.dt, 18.0f);
            float dy = dockedTabY.toward(dockY, ctx.dt, 18.0f);
            float progress = settingsProgress.value();
            float px = wx + dx + (hx - dx) * progress;
            float py = wy + dy + (header[1] - wy - dy) * progress;
            float pw = tabW.toward(header[2], ctx.dt, 18.0f);
            draw.rect(px, py, pw, TAB_H, 3.0f, UiTheme.TAB_ACTIVE);
        }
        for (int i = 0; i < categories.size(); i++) {
            Category value = categories.get(i);
            float[] b = tabBounds(i, iconsOnly);
            boolean selected = value == category && query.isEmpty();
            float hover = tabHover.get(value).toward(ctx.hovered(b[0], b[1], b[2], b[3]) ? 1.0f : 0.0f, ctx.dt, 16.0f);
            int textColor = selected ? UiTheme.TAB_TEXT_ACTIVE : UiTheme.mix(UiTheme.TAB_TEXT, UiTheme.TAB_TEXT_HOVER, hover);
            int iconColor = selected ? UiTheme.ACCENT : textColor;
            float tabMid = b[1] + b[3] * 0.5f;
            draw.categoryIcon(value, b[0] + TAB_PAD + TAB_ICON * 0.5f, tabMid, TAB_ICON, iconColor);
            if (!iconsOnly) {
                draw.textMid(ClickGuiLanguage.category(value).toUpperCase(Locale.ROOT), b[0] + TAB_PAD + TAB_ICON + TAB_GAP,
                        tabMid + 0.5f, font, textColor);
            }
        }
        drawAccountCard();
        drawThemeToggle();
    }

    private float contentX() { return wx + sidebarWidth(); }
    private float contentY() { return wy + UiTheme.HEADER_H; }
    private float contentW() { return ww - UiTheme.SIDEBAR_W; }
    private float contentH() { return wh - UiTheme.HEADER_H - UiTheme.FOOTER_H; }

    private View view() {
        return query.isEmpty() ? views.computeIfAbsent(category, ignored -> new View()) : searchView;
    }

    private List<UiGroup> currentGroups() {
        return query.isEmpty() ? groups.getOrDefault(category, List.of()) : searchView.shown;
    }

    /** Settings and input belong to the selected module; Preview has its own panel. */
    private List<UiBox> currentBoxes() {
        return boxes(view(), currentGroups());
    }

    private List<UiBox> boxes(View view, List<UiGroup> list) {
        if (settingsProgress.value() <= 0) return List.of();
        Module selected = activeModule(view, list);
        for (UiGroup group : list) if (group.module == selected) return List.of(group);
        return List.of();
    }

    /** Whether an open popup covers any part of the rectangle (design units). */
    boolean popupOver(float x, float y, float w, float h) {
        for (UiPopup popup : popups) {
            if (!popup.closing() && popup.x < x + w && popup.x + popup.w > x && popup.y < y + h && popup.y + popup.h > y) {
                return true;
            }
        }
        return false;
    }

    private float sideTop() {
        float top = contentY() + 11.0f;
        if (categories.isEmpty()) return top;
        float[] last = dockedTabBounds(categories.size() - 1, tabsIconsOnly());
        return top + (last[1] + last[3] + 8.0f - top) * (1.0f - settingsProgress.value());
    }

    private float sideHeight() { return wy + wh - UiTheme.FOOTER_H - 5.0f - sideTop(); }

    private void drawSidebar(View view, List<UiGroup> list) {
        UiDraw draw = ctx.draw;
        float top = sideTop();
        float height = sideHeight();
        float maxSide = Math.max(0.0f, list.size() * SIDE_ITEM_H - height);
        view.sideScroll = clamp(view.sideScroll, 0.0f, maxSide);
        float offset = view.sideScrollMotion.toward(view.sideScroll, ctx.dt, 16.0f);
        Module active = activeModule(view, list);
        UiFont font = UiTheme.label();
        float width = sidebarWidth();
        try (var clip = draw.clip(wx, top - 2.0f, width, height + 4.0f)) {
            for (int i = 0; i < list.size(); i++) {
                UiGroup group = list.get(i);
                float iy = top + i * SIDE_ITEM_H - offset;
                if (iy + SIDE_ITEM_H < top - 2.0f || iy > top + height) continue;
                boolean hovered = ctx.hovered(wx, iy, width, SIDE_ITEM_H);
                int color = view.settingsOpen && group.module == active ? UiTheme.SIDE_TEXT_ACTIVE
                        : hovered ? UiTheme.LABEL
                        : group.module.isEnabled() ? UiTheme.SIDE_TEXT_ENABLED : UiTheme.SIDE_TEXT;
                draw.textMid(UiTheme.fit(group.title(), font, width - 22.0f), wx + 16.0f,
                        iy + SIDE_ITEM_H * 0.5f, font, color);
                if (group.module.isEnabled()) {
                    draw.rect(wx + 9.0f, iy + (SIDE_ITEM_H - 16.0f) * .5f, 2, 16, 1, UiTheme.ACCENT);
                }
            }
            if (list.isEmpty()) {
                draw.textMid(query.isEmpty() ? ClickGuiLanguage.text("No modules") : ClickGuiLanguage.text("No matches"), wx + 16, top + SIDE_ITEM_H * .5f,
                        font, UiTheme.MUTED);
            }
        }
    }

    /** Selection stays fixed while settings scroll, and is remembered per category. */
    private Module activeModule(View view, List<UiGroup> list) {
        if (list.isEmpty()) return null;
        if (view.selected != null) {
            for (UiGroup group : list) if (group.module == view.selected) return view.selected;
        }
        view.selected = list.get(0).module;
        view.scroll = 0;
        return view.selected;
    }

    private void drawContent(View view, List<UiBox> list) {
        if (settingsProgress.value() <= 0) return;
        UiDraw draw = ctx.draw;
        float cx = contentX(), cy = contentY(), cw = contentW(), ch = contentH();
        float columnW = cw - UiTheme.CONTENT_PAD * 2;
        String selected = view.selected == null ? "" : view.selected.getName();
        String key = (query.isEmpty() ? displayedCategory.name() : "?" + query) + "|" + selected + "|" + Math.round(columnW);
        boolean snap = !key.equals(layoutKey);
        layoutKey = key;

        float total = 0;
        for (UiBox group : list) {
            group.place(0, 0, snap);
            total = group.targetHeight();
        }
        view.maxScroll = Math.max(0.0f, total + UiTheme.CONTENT_PAD * 2 - ch);
        view.scroll = clamp(view.scroll, 0.0f, view.maxScroll);
        if (snap) view.scrollMotion.snap(view.scroll);
        float scroll = view.scrollMotion.toward(view.scroll, ctx.dt, 15.0f);

        float fade = contentFade.toward(1.0f, ctx.dt, 12.0f);
        try (var clip = draw.clip(cx, cy, visibleContentWidth(), ch)) {
            try (var faded = draw.push()) {
                draw.translate(0.0f, (1.0f - fade) * 6.0f);
                draw.opacity(fade * settingsProgress.value());
                float originY = cy + UiTheme.CONTENT_PAD - scroll;
                for (UiBox box : list) box.render(ctx, cx + UiTheme.CONTENT_PAD, originY, columnW, cy, cy + ch, 1.0f);
                if (list.isEmpty()) {
                    draw.textCenter(query.isEmpty() ? ClickGuiLanguage.text("No modules") : ClickGuiLanguage.text("Nothing matches") + " \"" + query + "\"",
                            cx + cw * 0.5f, cy + ch * 0.4f, UiTheme.label(), UiTheme.MUTED);
                }
            }
        }
        if (view.maxScroll > 0.5f && settingsProgress.value() > .98f) {
            // A thin bar that only firms up while scrolling or when the cursor is near it.
            boolean moving = Math.abs(scroll - view.scroll) > 0.5f;
            boolean near = ctx.hovered(cx + cw - 12.0f, cy, 12.0f, ch);
            float shown = scrollbar.toward(moving || near ? 1.0f : 0.35f, ctx.dt, moving ? 20.0f : 6.0f);
            float trackH = ch - 12.0f;
            float thumbH = Math.max(18.0f, trackH * ch / (ch + view.maxScroll));
            float thumbY = cy + 6.0f + (trackH - thumbH) * (scroll / view.maxScroll);
            draw.rect(cx + cw - 5.0f, thumbY, 2.0f, thumbH, 1.0f, UiTheme.alpha(UiTheme.SCROLLBAR, shown));
        }
    }

    private float footerIconX(int index) {
        return index == 0 ? wx + 16.0f : wx + panelWidth() - 19.0f;
    }

    private float searchX() { return footerIconX(0) + 16.0f; }

    private void drawFooter() {
        UiDraw draw = ctx.draw;
        float fy = wy + wh - UiTheme.FOOTER_H;
        float width = panelWidth();
        draw.vertical(wx, fy - SHADE, width, SHADE, 0x00000000, UiTheme.SHADE);
        draw.rect(wx, fy, width, UiTheme.FOOTER_H, UiTheme.RADIUS, UiTheme.FOOTER);
        draw.rect(wx, fy, width, UiTheme.RADIUS, UiTheme.FOOTER);
        draw.rect(wx, fy, width, 0.5f, UiTheme.DIVIDER);
        float mid = fy + UiTheme.FOOTER_H * 0.5f;
        // Saving is an action on a named configuration row.  Keeping the footer to
        // search + config leaves the row actions unambiguous and removes the old
        // one-click save path that always wrote the implicit default file.
        String[] icons = {UiTheme.I_SEARCH, UiTheme.I_FOLDER};
        for (int i = 0; i < icons.length; i++) {
            float ix = footerIconX(i);
            float hover = footerHover[i].toward(ctx.hovered(ix - 9, fy, 18, UiTheme.FOOTER_H) ? 1.0f : 0.0f, ctx.dt, 16.0f);
            boolean active = (i == 0 && searchActive) || (i == 1 && isPopupOpen(icons[1]));
            int color = active ? UiTheme.ACCENT : UiTheme.mix(UiTheme.ICON, UiTheme.ICON_HOVER, hover);
            draw.icon(icons[i], ix, mid, 11.0f, color);
        }
        float open = searchOpen.toward(searchActive ? 1.0f : 0.0f, ctx.dt, 16.0f);
        float fieldX = searchX();
        if (open > 0.01f) {
            float fieldW = searchWidth() * open;
            draw.rect(fieldX, mid - 7.0f, fieldW, 14.0f, UiTheme.FIELD_RADIUS, UiTheme.FIELD);
            try (var clip = draw.clip(fieldX, mid - 8.0f, fieldW, 16.0f)) {
                search.render(draw, fieldX + 6.0f, mid, fieldW - 12.0f, UiTheme.field(), UiTheme.LABEL,
                        focus == searchSink, ClickGuiLanguage.text("Search modules and settings"), UiTheme.MUTED);
            }
        }
        float toastVisible = toastAlpha.toward(System.currentTimeMillis() - toastAt < 2200L && !toast.isEmpty()
                ? 1.0f : 0.0f, ctx.dt, 10.0f);
        if (toastVisible > 0.01f) {
            float tx = fieldX + searchWidth() * open + (open > 0.01f ? 12.0f : 0.0f);
            try (var clip = draw.clip(tx, fy, Math.max(0, footerIconX(1) - 14 - tx), UiTheme.FOOTER_H)) {
                draw.textMid(toast, tx, mid, UiTheme.field(), UiTheme.alpha(UiTheme.FIELD_TEXT_HOVER, toastVisible));
            }
        }
        // Resize grip: three dots in the corner.
        if (settingsProgress.value() > .98f) {
            int gripColor = drag == 2 || ctx.hovered(wx + width - GRIP, wy + wh - GRIP, GRIP, GRIP) ? UiTheme.ICON_HOVER : UiTheme.SCROLLBAR;
            for (int i = 0; i < 3; i++) {
                draw.rect(wx + width - 4.0f - i * 2.5f, wy + wh - 4.0f, 1.2f, 1.2f, 0.6f, gripColor);
            }
        }
    }

    private float searchWidth() { return Math.min(SEARCH_W, Math.max(0, footerIconX(1) - 14 - searchX())); }

    // ── Search ───────────────────────────────────────────────────────────────

    private void openSearch() {
        searchActive = true;
        search.focused();
        focus(searchSink);
    }

    private void closeSearch() {
        searchActive = false;
        search.set("");
        setQuery("");
        focus(null);
    }

    private void setQuery(String text) {
        String next = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        boolean changed = !next.equals(query);
        query = next;
        if (query.isEmpty()) {
            for (List<UiGroup> list : groups.values()) for (UiGroup group : list) group.filter("");
            searchView.shown = List.of();
        } else {
            List<UiGroup> matches = new ArrayList<>();
            for (Category value : categories) {
                for (UiGroup group : groups.getOrDefault(value, List.of())) if (group.filter(query)) matches.add(group);
            }
            searchView.shown = matches;
        }
        if (changed) {
            resetCategoryTransition();
            searchView.scroll = 0.0f;
            searchView.selected = null;
            searchView.settingsOpen = true;
            contentFade.snap(0.6f);
            closeAllPopups();
        }
    }

    // ── Input ────────────────────────────────────────────────────────────────

    private UiPopup topPopupAt(double mx, double my) {
        for (int i = popups.size() - 1; i >= 0; i--) if (popups.get(i).contains(mx, my)) return popups.get(i);
        return null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!acceptsInput()) return true;
        var pointer = PanelClickGui.mapPointer(this, mouseX, mouseY);
        mouseX = pointer.x; mouseY = pointer.y;
        double mx = mouseX / scale, my = mouseY / scale;
        mouseDown = true;
        UiPopup popup = topPopupAt(mx, my);
        if (popup != null) {
            // Close popups stacked above the one that was clicked; widgets re-take focus themselves.
            closeFrom(popups.indexOf(popup) + 1);
            focus(null);
            popup.mouseClicked(ctx, mx, my, button);
            return true;
        }
        // A click outside closes every popup; clicking the field that owns one only closes it.
        Object topOwner = null;
        for (int i = popups.size() - 1; i >= 0; i--) {
            if (!popups.get(i).closing()) {
                topOwner = popups.get(i).owner();
                break;
            }
        }
        suppressedOwner = topOwner;
        closeAllPopups();
        focus(null);
        try {
            return handleClick(mx, my, button) || super.mouseClicked(mouseX, mouseY, button);
        } finally {
            suppressedOwner = null;
        }
    }

    private boolean handleClick(double mx, double my, int button) {
        float[] account = accountBounds();
        if (accountVisibility.value() > 0.1f
                && UiContext.inside(mx, my, account[0], account[1], account[2], account[3])) {
            if (button == 0) accountExpanded = !accountExpanded;
            return true;
        }
        if (accountExpanded || accountDetailsProgress.value() > .01f) {
            float[] details = accountDetailsBounds();
            float detailHeight = details[3] * Math.max(.01f, accountDetailsProgress.value());
            if (!UiContext.inside(mx, my, details[0], details[1], details[2], detailHeight)) accountExpanded = false;
        }
        float[] theme = themeBounds();
        if (UiContext.inside(mx, my, theme[0], theme[1], theme[2], theme[3])) {
            if (button == 0) {
                UiTheme.mode(!UiTheme.light(), true);
                if (Sin30Client.instance != null) Sin30Client.instance.getConfigManager().saveAll();
            }
            return true;
        }
        // Footer.
        float fy = wy + wh - UiTheme.FOOTER_H;
        float width = panelWidth();
        if (settingsProgress.value() > .98f && UiContext.inside(mx, my, wx + width - GRIP, wy + wh - GRIP, GRIP, GRIP) && button == 0) {
            drag = 2;
            startW = ww;
            startH = wh;
            startX = (float) mx;
            startY = (float) my;
            return true;
        }
        if (UiContext.inside(mx, my, wx, fy, width, UiTheme.FOOTER_H)) {
            if (button != 0) return true;
            if (UiContext.inside(mx, my, footerIconX(0) - 9, fy, 18, UiTheme.FOOTER_H)) {
                if (searchActive) closeSearch();
                else openSearch();
            } else if (UiContext.inside(mx, my, footerIconX(1) - 9, fy, 18, UiTheme.FOOTER_H)) {
                togglePopup(UiTheme.I_FOLDER, () -> new UiConfigPopup(UiTheme.I_FOLDER, this), footerIconX(1) + 9 - UiConfigPopup.WIDTH, fy,
                        UiConfigPopup.WIDTH,
                        UiTheme.FOOTER_H, false);
            } else if (searchActive && UiContext.inside(mx, my, searchX(), fy, searchWidth(), UiTheme.FOOTER_H)) {
                search.focused();
                focus(searchSink);
            }
            return true;
        }
        // Tabs remain clickable while moving between the header and the module list.
        boolean iconsOnly = tabsIconsOnly();
        for (int i = 0; i < categories.size(); i++) {
            float[] b = tabBounds(i, iconsOnly);
            if (UiContext.inside(mx, my, b[0], b[1], b[2], b[3])) {
                if (button == 0) switchCategory(categories.get(i));
                return true;
            }
        }
        // Empty header space drags the window.
        if (UiContext.inside(mx, my, wx, wy, width, UiTheme.HEADER_H)) {
            if (button == 0) {
                drag = 1;
                dragOffsetX = (float) mx - wx;
                dragOffsetY = (float) my - wy;
            }
            return true;
        }
        if (preview.mouseClicked(ctx, mx, my, button)) return true;
        if (!UiContext.inside(mx, my, wx, wy, width, wh)) return false;
        // The fading rows do not share the target category's input geometry yet.
        if (categoryTransitioning()) return true;
        // Sidebar navigation.
        if (UiContext.inside(mx, my, wx, sideTop() - 2.0f, sidebarWidth(), sideHeight() + 4.0f)) {
            View view = view();
            List<UiGroup> list = currentGroups();
            float top = sideTop() - view.sideScrollMotion.value();
            int index = (int) Math.floor((my - top) / SIDE_ITEM_H);
            if ((button == 0 || button == 1) && index >= 0 && index < list.size()) {
                UiGroup group = list.get(index);
                for (UiBox previous : currentBoxes()) previous.mouseReleased();
                boolean collapse = button == 1 && view.settingsOpen && view.selected == group.module;
                view.selected = group.module;
                view.settingsOpen = !collapse;
                if (!collapse) {
                    view.scroll = 0;
                    view.scrollMotion.snap(0);
                    contentFade.snap(.6f);
                }
                layoutKey = "";
                group.flash();
                if (button == 0) group.module.toggle();
            }
            return true;
        }
        // Group boxes.
        if (view().settingsOpen && UiContext.inside(mx, my, contentX(), contentY(), visibleContentWidth(), contentH())) {
            for (UiBox box : currentBoxes()) if (box.mouseClicked(ctx, mx, my, button)) return true;
        }
        return true;
    }

    private void switchCategory(Category next) {
        if (searchActive) closeSearch();
        if (next == category) return;
        for (UiBox box : currentBoxes()) box.mouseReleased();
        categoryDirection = Integer.compare(next.ordinal(), category.ordinal());
        category = next;
        beginCategoryTransition();
    }

    private boolean categoryTransitioning() {
        return displayedCategory != category || categoryAlpha < 1.0f;
    }

    private void beginCategoryTransition() {
        categoryFromAlpha = categoryAlpha;
        categoryFromOffset = categoryOffset;
        categoryElapsed = 0;
    }

    private void resetCategoryTransition() {
        displayedCategory = category;
        categoryAlpha = 1;
        categoryOffset = 0;
        beginCategoryTransition();
    }

    /** Outgoing 80ms, incoming 140ms; retarget from the visible values, including on reversal. */
    private void advanceCategoryTransition(float dt) {
        while (dt > 0 && categoryTransitioning()) {
            boolean outgoing = displayedCategory != category;
            float duration = outgoing ? .08f : .14f;
            float step = Math.min(dt, duration - categoryElapsed);
            categoryElapsed += step;
            dt -= step;
            float t = clamp(categoryElapsed / duration, 0, 1);
            float eased = t * t * (3 - 2 * t);
            float targetAlpha = outgoing ? 0 : 1;
            float targetOffset = outgoing ? -12 * categoryDirection : 0;
            categoryAlpha = categoryFromAlpha + (targetAlpha - categoryFromAlpha) * eased;
            categoryOffset = categoryFromOffset + (targetOffset - categoryFromOffset) * eased;
            if (categoryElapsed < duration) return;
            categoryAlpha = targetAlpha;
            categoryOffset = targetOffset;
            if (outgoing) {
                displayedCategory = category;
                categoryOffset = 12 * categoryDirection;
                layoutKey = "";
            }
            beginCategoryTransition();
        }
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (!acceptsInput()) return true;
        ctx.dragDeltaX = dx / scale;
        var pointer = PanelClickGui.mapPointer(this, mouseX, mouseY);
        mouseX = pointer.x; mouseY = pointer.y;
        double mx = mouseX / scale, my = mouseY / scale;
        if (drag == 1) {
            if (mouseX < -999999) return true;
            wx = (float) mx - dragOffsetX;
            wy = (float) my - dragOffsetY;
            keepOnScreen();
            return true;
        }
        if (drag == 2) {
            if (mouseX < -999999) return true;
            ww = clamp(startW + (float) mx - startX, UiTheme.MIN_W,
                    panelMode() ? UiTheme.MAX_W : Math.min(UiTheme.MAX_W, sw - wx - UiTheme.PREVIEW_GAP - UiTheme.PREVIEW_W - 4));
            wh = clamp(startH + (float) my - startY, UiTheme.MIN_H,
                    panelMode() ? UiTheme.MAX_H : Math.min(UiTheme.MAX_H, sh - wy - 4));
            return true;
        }
        for (UiPopup popup : popups) popup.mouseDragged(ctx, mx, my);
        if (!categoryTransitioning() && view().settingsOpen) for (UiBox box : currentBoxes()) box.mouseDragged(ctx, mx, my);
        preview.mouseDragged(ctx, mx, my);
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (!acceptsInput()) return true;
        mouseDown = false;
        if (drag != 0) {
            drag = 0;
            saveLayout();
        }
        for (UiPopup popup : popups) popup.mouseReleased();
        for (UiBox box : currentBoxes()) box.mouseReleased();
        preview.mouseReleased();
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (!acceptsInput()) return true;
        var pointer = PanelClickGui.mapPointer(this, mouseX, mouseY);
        mouseX = pointer.x; mouseY = pointer.y;
        double mx = mouseX / scale, my = mouseY / scale;
        UiPopup popup = topPopupAt(mx, my);
        if (popup != null) return popup.mouseScrolled(ctx, mx, my, scrollY);
        if (categoryTransitioning()) return false;
        boolean iconsOnly = tabsIconsOnly();
        for (int i = 0; i < categories.size(); i++) {
            float[] b = tabBounds(i, iconsOnly);
            if (UiContext.inside(mx, my, b[0], b[1], b[2], b[3])) return false;
        }
        View view = view();
        if (UiContext.inside(mx, my, wx, sideTop() - 2.0f, sidebarWidth(), sideHeight() + 4.0f)) {
            view.sideScroll -= (float) scrollY * SIDE_ITEM_H * 1.5f;
            return true;
        }
        if (!view.settingsOpen || !UiContext.inside(mx, my, contentX(), contentY(), visibleContentWidth(), contentH())) return false;
        // Holding Shift turns the wheel over a field into fine adjustment instead of scrolling.
        if (minecraft != null && GLFW.glfwGetKey(minecraft.getWindow().getWindow(), GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS) {
            for (UiBox box : currentBoxes()) if (box.mouseScrolled(ctx, mx, my, scrollY)) return true;
        }
        closeAllPopups();
        view.scroll = clamp(view.scroll - (float) scrollY * 34.0f, 0.0f, view.maxScroll);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (!acceptsInput()) return true;
        if (focus != null && focus.keyPressed(key, modifiers)) return true;
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            for (int i = popups.size() - 1; i >= 0; i--) {
                if (!popups.get(i).closing()) {
                    popups.get(i).close();
                    return true;
                }
            }
            if (searchActive) {
                closeSearch();
                return true;
            }
            onClose();
            return true;
        }
        if (key == GLFW.GLFW_KEY_F && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0) {
            openSearch();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (!acceptsInput()) return true;
        if (focus != null && focus.charTyped(codePoint)) return true;
        return super.charTyped(codePoint, modifiers);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private void fitWindow() {
        float availableW = sw - UiTheme.PREVIEW_GAP - UiTheme.PREVIEW_W - 8;
        ww = clamp(ww, Math.min(UiTheme.MIN_W, availableW), Math.min(UiTheme.MAX_W, availableW));
        wh = clamp(wh, Math.min(UiTheme.MIN_H, sh - 8), Math.min(UiTheme.MAX_H, sh - 8));
        keepOnScreen();
    }

    private void keepOnScreen() {
        if (panelMode()) return;
        wx = clamp(wx, 4, sw - totalWidth() - 4);
        wy = clamp(wy, 8, sh - wh - 8);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(Math.max(min, max), value));
    }

}
