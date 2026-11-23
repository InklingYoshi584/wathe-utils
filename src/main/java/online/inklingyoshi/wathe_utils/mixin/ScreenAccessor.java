package online.inklingyoshi.wathe_utils.mixin;

import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes {@code Screen#addDrawableChild} to the inventory mixin; the method itself is
 * protected, so a plain cast or call cannot reach it.
 */
@Mixin(Screen.class)
public interface ScreenAccessor {

    @Invoker("addDrawableChild")
    Element invokeAddDrawableChild(Element element);
}
