package com.jeeklee.loft.upload.application.service;

import com.jeeklee.loft.upload.domain.model.LyricsKind;

/** The lyrics of an upload, for its owner's edit screen. */
public record UploadLyrics(String lyrics, LyricsKind lyricsKind) {}
