package com.example.friendlocator.gui;

import com.example.friendlocator.FriendLocatorClient;
import com.example.friendlocator.config.FriendConfig;
import com.example.friendlocator.net.Direct;
import com.example.friendlocator.net.PositionSync;
import com.example.friendlocator.net.Relay;
import com.example.friendlocator.render.FriendHud;
import com.example.friendlocator.sync.DimUtil;
import com.example.friendlocator.sync.FriendStates;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Меню мода: страница «Друзья» (код комнаты, список) и страница «Настройки». */
public class FriendListScreen extends Screen {

    private static final int PAGE = 6;

    private TextFieldWidget nameField;
    private String status = "";
    private int page = 0;
    private enum View { MAIN, SETTINGS, DIRECT }

    private View view = View.MAIN;          // какая страница открыта
    private TextFieldWidget portField;
    private TextFieldWidget addrField;
    private String directNote = "";
    private boolean editMode = false;   // режим перемещения панели
    private boolean dragging = false;
    private double grabDX, grabDY;

    public FriendListScreen() {
        super(Text.translatable("gui.friendlocator.title"));
    }

    // ------------------------------------------------------------------ построение

    @Override
    protected void init() {
        int cx = this.width / 2;
        switch (view) {
            case SETTINGS -> initSettings(cx);
            case DIRECT -> initDirect(cx);
            default -> initMain(cx);
        }
    }

    private void initMain(int cx) {
        FriendConfig cfg = FriendLocatorClient.config;

        this.nameField = new TextFieldWidget(this.textRenderer, cx - 100, 60, 150, 20,
                Text.translatable("gui.friendlocator.room"));
        this.nameField.setMaxLength(64);
        this.nameField.setText(cfg.roomCode);
        addDrawableChild(this.nameField);

        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.friendlocator.send"), b -> connect())
                .dimensions(cx + 55, 60, 100, 20).build());

        List<String> friends = cfg.friends;
        int maxPage = Math.max(0, (friends.size() - 1) / PAGE);
        if (page > maxPage) page = maxPage;

        int y = 100;
        for (int i = page * PAGE; i < Math.min(friends.size(), (page + 1) * PAGE); i++) {
            final String name = friends.get(i);
            boolean online = PositionSync.isOnline(this.client, name);
            String label = (online ? "● " : "○ ") + name;
            // клик по нику — скопировать координаты
            addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> copyCoords(name))
                    .dimensions(cx - 100, y, 150, 20).build());
            addDrawableChild(ButtonWidget.builder(Text.translatable("gui.friendlocator.remove"), b -> {
                FriendLocatorClient.config.removeFriend(name);
                FriendLocatorClient.states.remove(name);
                Relay.forget(name);
                this.clearAndInit();
            }).dimensions(cx + 55, y, 100, 20).build());
            y += 24;
        }

        if (maxPage > 0) {
            addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> {
                page = Math.max(0, page - 1);
                this.clearAndInit();
            }).dimensions(cx - 100, this.height - 52, 45, 20).build());
            addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> {
                page = Math.min(maxPage, page + 1);
                this.clearAndInit();
            }).dimensions(cx - 51, this.height - 52, 45, 20).build());
        }

        // нижний ряд: Готово | Настройки | Mode: ON/OFF
        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"), b -> this.close())
                .dimensions(cx - 100, this.height - 28, 80, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Настройки"), b -> {
            view = View.SETTINGS;
            this.clearAndInit();
        }).dimensions(cx - 17, this.height - 28, 85, 20).build());
        addDrawableChild(ButtonWidget.builder(onOff("Mode", cfg.showHud), b -> {
            cfg.showHud = !cfg.showHud;
            cfg.save();
            b.setMessage(onOff("Mode", cfg.showHud));
        }).dimensions(cx + 71, this.height - 28, 84, 20).build());
    }

    private void initSettings(int cx) {
        FriendConfig cfg = FriendLocatorClient.config;
        int step = Math.max(20, Math.min(24, (this.height - 90) / 7));
        int y = 40;

        // метки над друзьями
        addDrawableChild(ButtonWidget.builder(onOff("Метки над друзьями", cfg.showWorldMarkers), b -> {
            cfg.showWorldMarkers = !cfg.showWorldMarkers;
            cfg.save();
            b.setMessage(onOff("Метки над друзьями", cfg.showWorldMarkers));
        }).dimensions(cx - 100, y, 255, 20).build());
        y += step;

        // галочка: второе измерение
        addDrawableChild(ButtonWidget.builder(checkbox("Показывать второе измерение", cfg.showSecondDim), b -> {
            cfg.showSecondDim = !cfg.showSecondDim;
            cfg.save();
            b.setMessage(checkbox("Показывать второе измерение", cfg.showSecondDim));
        }).dimensions(cx - 100, y, 255, 20).build());
        y += step;

        // раскладка панели
        addDrawableChild(ButtonWidget.builder(layoutText(cfg.verticalLayout), b -> {
            cfg.verticalLayout = !cfg.verticalLayout;
            cfg.save();
            b.setMessage(layoutText(cfg.verticalLayout));
        }).dimensions(cx - 100, y, 255, 20).build());
        y += step;

        // масштабы
        scaleRow(cx, y, "Масштаб текста", () -> cfg.hudScale, v -> cfg.hudScale = v);
        y += step;
        scaleRow(cx, y, "Масштаб меток", () -> cfg.markerScale, v -> cfg.markerScale = v);
        y += step;

        // EDIT — перемещение панели
        addDrawableChild(ButtonWidget.builder(onOff("EDIT (перемещение панели)", editMode), b -> {
            editMode = !editMode;
            b.setMessage(onOff("EDIT (перемещение панели)", editMode));
        }).dimensions(cx - 100, y, 255, 20).build());

        y += step;

        // прямое соединение
        addDrawableChild(ButtonWidget.builder(Text.literal("Прямое соединение..."), b -> {
            view = View.DIRECT;
            editMode = false;
            this.clearAndInit();
        }).dimensions(cx - 100, y, 255, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Назад"), b -> {
            view = View.MAIN;
            editMode = false;
            this.clearAndInit();
        }).dimensions(cx - 100, this.height - 28, 255, 20).build());
    }

    private void initDirect(int cx) {
        FriendConfig cfg = FriendLocatorClient.config;

        // порт для приёма + переключатель «я хост»
        this.portField = new TextFieldWidget(this.textRenderer, cx - 100, 50, 100, 20, Text.literal("Порт"));
        this.portField.setMaxLength(5);
        this.portField.setText(Integer.toString(cfg.directPort));
        addDrawableChild(this.portField);
        addDrawableChild(ButtonWidget.builder(onOff("Я хост", cfg.directHostMode), b -> {
            cfg.directHostMode = !cfg.directHostMode;
            cfg.save();
            b.setMessage(onOff("Я хост", cfg.directHostMode));
        }).dimensions(cx + 5, 50, 150, 20).build());

        // адрес хоста (для того, кто подключается)
        this.addrField = new TextFieldWidget(this.textRenderer, cx - 100, 92, 255, 20, Text.literal("Адрес"));
        this.addrField.setMaxLength(100);
        this.addrField.setText(cfg.directAddress);
        addDrawableChild(this.addrField);

        addDrawableChild(ButtonWidget.builder(Text.literal("Применить"), b -> applyDirect())
                .dimensions(cx - 100, 120, 255, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Назад"), b -> {
            view = View.SETTINGS;
            this.clearAndInit();
        }).dimensions(cx - 100, this.height - 28, 255, 20).build());
    }

    private void applyDirect() {
        FriendConfig cfg = FriendLocatorClient.config;
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            directNote = "Порт должен быть числом от 1 до 65535.";
            return;
        }
        if (port < 1 || port > 65535) {
            directNote = "Порт должен быть числом от 1 до 65535.";
            return;
        }
        String addr = addrField.getText().trim();
        if (!addr.isEmpty() && Direct.parseAddress(addr) == null) {
            directNote = "Адрес в формате IP:порт, например 1.2.3.4:7777.";
            return;
        }
        cfg.directPort = port;
        cfg.directAddress = addr;
        cfg.save();
        if (cfg.roomCode == null || cfg.roomCode.trim().isEmpty()) {
            directNote = "Сначала введите код комнаты на главной странице.";
            return;
        }
        Relay.restart();
        directNote = "Применено.";
    }

    private void scaleRow(int cx, int y, String label, Supplier<Float> get, Consumer<Float> set) {
        FriendConfig cfg = FriendLocatorClient.config;
        addDrawableChild(ButtonWidget.builder(Text.literal("-"), b -> {
            set.accept(snap(get.get() - 0.25f));
            cfg.save();
            this.clearAndInit();
        }).dimensions(cx - 100, y, 30, 20).build());
        // нажатие на середину — сброс к 1.00x
        addDrawableChild(ButtonWidget.builder(
                Text.literal(label + ": " + String.format(Locale.US, "%.2fx", get.get())), b -> {
                    set.accept(1.0f);
                    cfg.save();
                    this.clearAndInit();
                }).dimensions(cx - 67, y, 189, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("+"), b -> {
            set.accept(snap(get.get() + 0.25f));
            cfg.save();
            this.clearAndInit();
        }).dimensions(cx + 125, y, 30, 20).build());
    }

    private static float snap(float v) {
        return Math.max(0.5f, Math.min(3.0f, Math.round(v * 4.0f) / 4.0f));
    }

    // ------------------------------------------------------------------ подписи

    /** «Название: ON» — ON зелёным, OFF красным. */
    private static Text onOff(String label, boolean on) {
        return Text.literal(label + ": ")
                .append(Text.literal(on ? "ON" : "OFF").formatted(on ? Formatting.GREEN : Formatting.RED));
    }

    private static Text checkbox(String label, boolean on) {
        return Text.literal(on ? "[x] " : "[ ] ").formatted(on ? Formatting.GREEN : Formatting.GRAY)
                .append(Text.literal(label).formatted(Formatting.WHITE));
    }

    private static Text layoutText(boolean vertical) {
        return Text.literal("Раскладка панели: " + (vertical ? "вертикально (с переносом строк)" : "горизонтально"));
    }

    // ------------------------------------------------------------------ действия

    private void connect() {
        String code = nameField.getText().trim();
        if (!code.isEmpty() && code.length() < 8) {
            status = "Код слишком короткий: минимум 8 символов.";
            return;
        }
        FriendLocatorClient.config.roomCode = code;
        FriendLocatorClient.config.save();
        Relay.restart();
        status = code.isEmpty() ? "Отключено от комнаты." : "";
    }

    /** Копирует координаты друга («x y z» в его измерении) в буфер обмена. */
    private void copyCoords(String name) {
        FriendStates.FriendState st = FriendLocatorClient.states.get(name);
        if (st.lastUpdate == 0) {
            status = "Пока нет координат " + name + ".";
            return;
        }
        Vec3d p = st.getSmoothed(System.currentTimeMillis());
        String text = (int) Math.floor(p.x) + " " + (int) Math.floor(p.y) + " " + (int) Math.floor(p.z);
        this.client.keyboard.setClipboard(text);
        status = "Скопировано: " + text + " (" + DimUtil.shortName(st.dim) + ")";
    }

    // ------------------------------------------------------------------ перетаскивание панели (только в режиме EDIT)

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (editMode && button == 0 && FriendHud.contains(mx, my)) {
            dragging = true;
            FriendLocatorClient.config.hudX = FriendHud.panelX();
            FriendLocatorClient.config.hudY = FriendHud.panelY();
            grabDX = mx - FriendLocatorClient.config.hudX;
            grabDY = my - FriendLocatorClient.config.hudY;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) {
            FriendLocatorClient.config.hudX = Math.max(0, (int) (mx - grabDX));
            FriendLocatorClient.config.hudY = Math.max(0, (int) (my - grabDY));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging && button == 0) {
            dragging = false;
            FriendLocatorClient.config.save();
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    // ------------------------------------------------------------------ отрисовка

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);

        if (view == View.SETTINGS) {
            ctx.drawCenteredTextWithShadow(this.textRenderer, Text.literal("Настройки"), this.width / 2, 20, 0xFFFFFFFF);
            String hint = editMode ? "EDIT включён: перетащите панель мышью"
                    : "Включите EDIT, чтобы двигать панель с координатами";
            ctx.drawCenteredTextWithShadow(this.textRenderer, Text.literal(hint),
                    this.width / 2, this.height - 42, editMode ? 0xFFFFD75A : 0xFF909090);
        } else if (view == View.DIRECT) {
            int cx = this.width / 2;
            ctx.drawCenteredTextWithShadow(this.textRenderer, Text.literal("Прямое соединение"), cx, 20, 0xFFFFFFFF);
            ctx.drawTextWithShadow(this.textRenderer, "Порт для приёма (если у вас открыт порт):", cx - 100, 38, 0xFF909090);
            ctx.drawTextWithShadow(this.textRenderer, "Адрес друга-хоста IP:порт (если хост — он):", cx - 100, 80, 0xFF909090);
            ctx.drawCenteredTextWithShadow(this.textRenderer, Text.literal("Прямое: " + Direct.status()),
                    cx, 148, 0xFFFFD75A);
            if (!directNote.isEmpty()) {
                ctx.drawCenteredTextWithShadow(this.textRenderer, Text.literal(directNote), cx, 162, 0xFFFFFFFF);
            }
            ctx.drawCenteredTextWithShadow(this.textRenderer, Text.literal("Последний пакет: " + Relay.rxNote()),
                    cx, 176, 0xFF909090);
            ctx.drawCenteredTextWithShadow(this.textRenderer,
                    Text.literal("Код комнаты должен совпадать у обоих (он же шифрует данные)"),
                    cx, this.height - 42, 0xFF909090);
        } else {
            ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 20, 0xFFFFFFFF);
            ctx.drawCenteredTextWithShadow(this.textRenderer, Text.translatable("gui.friendlocator.hint"),
                    this.width / 2, 42, 0xFF909090);
            String line = status.isEmpty() ? "Связь: " + Relay.status() : status;
            ctx.drawCenteredTextWithShadow(this.textRenderer, Text.literal(line), this.width / 2, 85, 0xFFFFD75A);
            ctx.drawCenteredTextWithShadow(this.textRenderer, Text.literal("Клик по нику — скопировать координаты"),
                    this.width / 2, this.height - 66, 0xFF909090);
        }

        // панель с координатами — поверх размытия фона, чтобы было видно, что и куда двигаешь
        if (FriendLocatorClient.config.showHud || editMode) {
            FriendHud.drawPanel(ctx, this.client, editMode);
        }
    }
}
