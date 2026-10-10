/*
 * Pack Keeper - keeps a modpack's resource packs on without anyone's options.txt.
 * Copyright (C) 2026 Rusty Shackleford and nfx
 *
 * This program is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License
 * for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */
package com.nfx.packkeeper.mixin;

import net.minecraft.server.packs.repository.Pack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A pack fixed in position stays where it is on the pack screen (D-0005). The screen's mouse already
 * offers a fixed, required pack no arrows, but Shift and an arrow key ask only whether the pack the
 * other side is fixed, so the pack kept on top of everything could be pushed down beneath a player's
 * own for the rest of the session. A fixed pack now never offers to move either way.
 */
@Mixin(targets = "net.minecraft.client.gui.screens.packs.PackSelectionModel$EntryBase")
abstract class FixedPackStaysMixin {
    @Shadow
    @Final
    private Pack pack;

    @Inject(method = {"canMoveUp", "canMoveDown"}, at = @At("HEAD"), cancellable = true, require = 2)
    private void packkeeper$fixedStays(CallbackInfoReturnable<Boolean> cir) {
        if (pack.isFixedPosition()) {
            cir.setReturnValue(false);
        }
    }
}
