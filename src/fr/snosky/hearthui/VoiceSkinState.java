// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

/** Immutable UI state snapshot handed from {@link VoiceSkinController} to {@link VoiceSkinView}. */
final class VoiceSkinState {
    final String voiceState;
    final String command;
    final String answer;
    final String latestTool;
    final boolean streaming;
    final boolean announcement;
    final String speakerName;
    final int speakerColor;

    final String appearanceTheme;
    final Float backdropOpacity;
    final float textScale;
    final boolean reactive;

    final String paletteOption;
    final boolean showTools;

    VoiceSkinState(
        String voiceState,
        String command,
        String answer,
        String latestTool,
        boolean streaming,
        boolean announcement,
        String speakerName,
        String appearanceTheme,
        Float backdropOpacity,
        float textScale,
        boolean reactive,
        String paletteOption,
        boolean showTools
    ) {
        this(
            voiceState,
            command,
            answer,
            latestTool,
            streaming,
            announcement,
            speakerName,
            0,
            appearanceTheme,
            backdropOpacity,
            textScale,
            reactive,
            paletteOption,
            showTools
        );
    }

    VoiceSkinState(
        String voiceState,
        String command,
        String answer,
        String latestTool,
        boolean streaming,
        boolean announcement,
        String speakerName,
        int speakerColor,
        String appearanceTheme,
        Float backdropOpacity,
        float textScale,
        boolean reactive,
        String paletteOption,
        boolean showTools
    ) {
        this.voiceState = voiceState == null ? "idle" : voiceState;
        this.command = command == null ? "" : command;
        this.answer = answer == null ? "" : answer;
        this.latestTool = latestTool == null ? "" : latestTool;
        this.streaming = streaming;
        this.announcement = announcement;
        this.speakerName = speakerName == null ? "" : speakerName;
        this.speakerColor = speakerColor;
        this.appearanceTheme = appearanceTheme == null ? "auto" : appearanceTheme;
        this.backdropOpacity = backdropOpacity;
        this.textScale = textScale;
        this.reactive = reactive;
        this.paletteOption = paletteOption == null ? HearthPalette.OPT_WALNUT_HONEY : paletteOption;
        this.showTools = showTools;
    }
}
