package de.traxonlp.tinyhud.util;

import de.traxonlp.tinyhud.TinyHUD;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDLProperties;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.system.MemoryUtil;

import java.nio.file.Path;
import java.util.function.Consumer;

/** Native open/save dialogs (SDL). They don't block; results are delivered on the client thread. */
public final class FileDialogs {
    /** Never freed: SDL may invoke it from another thread, so there is no safe moment to release it. */
    private static final SDL_DialogFileCallback CALLBACK = SDL_DialogFileCallback.create(
            (userdata, fileList, filter) -> onResult(fileList));

    /** Receiver of the currently open dialog; only touched on the client thread. */
    private static Consumer<Path> pending;

    private FileDialogs() {
    }

    /** {@code onChosen} is not called if the user cancels. */
    public static void save(String title, String defaultName, Consumer<Path> onChosen) {
        show(SDLDialog.SDL_FILEDIALOG_SAVEFILE, title, defaultName, onChosen);
    }

    /** {@code onChosen} is not called if the user cancels. */
    public static void open(String title, Consumer<Path> onChosen) {
        show(SDLDialog.SDL_FILEDIALOG_OPENFILE, title, null, onChosen);
    }

    private static void show(int type, String title, String location, Consumer<Path> onChosen) {
        if (pending != null) return;   // one dialog at a time
        int props = SDLProperties.SDL_CreateProperties();
        try {
            SDLProperties.SDL_SetStringProperty(props, SDLDialog.SDL_PROP_FILE_DIALOG_TITLE_STRING, title);
            if (location != null) {
                SDLProperties.SDL_SetStringProperty(props, SDLDialog.SDL_PROP_FILE_DIALOG_LOCATION_STRING, location);
            }
            SDLProperties.SDL_SetPointerProperty(props, SDLDialog.SDL_PROP_FILE_DIALOG_WINDOW_POINTER,
                    Minecraft.getInstance().getWindow().handle());
            pending = onChosen;
            SDLDialog.SDL_ShowFileDialogWithProperties(type, CALLBACK, MemoryUtil.NULL, props);
        } finally {
            SDLProperties.SDL_DestroyProperties(props);
        }
    }

    /** {@code fileList} is a NULL-terminated {@code char**}, only valid during this call; NULL on error. */
    private static void onResult(long fileList) {
        String chosen = null;
        if (fileList == MemoryUtil.NULL) {
            TinyHUD.LOGGER.error("Native file dialog failed: {}", SDLError.SDL_GetError());
        } else {
            chosen = MemoryUtil.memUTF8Safe(MemoryUtil.memGetAddress(fileList));
        }
        String path = chosen;
        // schedule(), not execute(): SDL may call back before show() has returned.
        Minecraft.getInstance().schedule(() -> {
            Consumer<Path> receiver = pending;
            pending = null;
            if (receiver != null && path != null && !path.isBlank()) receiver.accept(Path.of(path));
        });
    }
}
