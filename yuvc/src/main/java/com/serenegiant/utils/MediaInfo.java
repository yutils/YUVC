package com.serenegiant.utils;
/*
 * libcommon
 * utility/helper classes for myself
 *
 * Copyright (c) 2014-2017 saki t_saki@serenegiant.com
 * Copyright (c) 2026 yujing 3373217@qq.com
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;
import android.text.TextUtils;

import androidx.annotation.RequiresApi;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

@RequiresApi(api = Build.VERSION_CODES.JELLY_BEAN)
public final class MediaInfo {

    public static JSONObject get() throws JSONException {
        final JSONObject result = new JSONObject();
        try {
            result.put("VIDEO", getVideo());
        } catch (final Exception e) {
            result.put("VIDEO", e.getMessage());
        }
        try {
            result.put("AUDIO", getAudio());
        } catch (final Exception e) {
            result.put("AUDIO", e.getMessage());
        }
        return result;
    }

    private static JSONObject getVideo() throws JSONException {
        final JSONObject result = new JSONObject();
        // 编解码器列表获取
        final int numCodecs = getCodecCount();
        for (int i = 0; i < numCodecs; i++) {
            final MediaCodecInfo codecInfo = getCodecInfoAt(i);
            final JSONObject codec = new JSONObject();
            final String[] types = codecInfo.getSupportedTypes();
            final int n = types.length;
            boolean isvideo = false;
            for (int j = 0; j < n; j++) {
                if (types[j].startsWith("video/")) {
                    isvideo = true;
                    codec.put(Integer.toString(j), types[j]);
                    final MediaCodecInfo.CodecCapabilities capabilities;
                    Thread.currentThread().setPriority(Thread.MAX_PRIORITY);
                    try {
                        capabilities = getCodecCapabilities(codecInfo, types[j]);
                    } finally {
                        // 元的優先度在戻
                        Thread.currentThread().setPriority(Thread.NORM_PRIORITY);
                    }
                    try {
                        final int[] colorFormats = capabilities.colorFormats;
                        final int m = colorFormats != null ? colorFormats.length : 0;
                        if (m > 0) {
                            final JSONObject caps = new JSONObject();
                            for (int k = 0; k < m; k++) {
                                caps.put(String.format(Locale.US, "COLOR_FORMAT(%d)", k), getColorFormatName(colorFormats[k]));
                            }
                            codec.put("COLOR_FORMATS", caps);
                        }
                    } catch (final Exception e) {
                        codec.put("COLOR_FORMATS", e.getMessage());
                    }
                    try {
                        final MediaCodecInfo.CodecProfileLevel[] profileLevel = capabilities.profileLevels;
                        final int m = profileLevel != null ? profileLevel.length : 0;
                        if (m > 0) {
                            final JSONObject profiles = new JSONObject();
                            for (int k = 0; k < m; k++) {
                                profiles.put(Integer.toString(k), getProfileLevelString(types[j], profileLevel[k]));
                            }
                            codec.put("PROFILES", profiles);
                        }
                    } catch (final Exception e) {
                        codec.put("PROFILES", e.getMessage());
                    }
                }
            }
            if (isvideo)
                result.put(codecInfo.getName(), codec);
        }
        return result;
    }

    private static JSONObject getAudio() throws JSONException {
        final JSONObject result = new JSONObject();
        // 编解码器列表获取
        final int numCodecs = getCodecCount();
        for (int i = 0; i < numCodecs; i++) {
            final MediaCodecInfo codecInfo = getCodecInfoAt(i);
            final JSONObject codec = new JSONObject();
            final String[] types = codecInfo.getSupportedTypes();
            final int n = types.length;
            boolean isaudio = false;
            for (int j = 0; j < n; j++) {
                if (types[j].startsWith("audio/")) {
                    isaudio = true;
                    codec.put(Integer.toString(j), types[j]);
                }
            }
            if (isaudio)
                result.put(codecInfo.getName(), codec);
        }
        return result;
    }

    /**
     * 指定的colorFormat表字符串获取
     *
     */
    public static String getColorFormatName(final int colorFormat) {
        return switch (colorFormat) {
            case MediaCodecInfo.CodecCapabilities.COLOR_Format12bitRGB444 -> "COLOR_Format12bitRGB444";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format16bitARGB1555 -> "COLOR_Format16bitARGB1555";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format16bitARGB4444 -> "COLOR_Format16bitARGB4444";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format16bitBGR565 -> "COLOR_Format16bitBGR565";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format16bitRGB565 -> "COLOR_Format16bitRGB565";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format18BitBGR666 -> "COLOR_Format18BitBGR666";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format18bitARGB1665 -> "COLOR_Format18bitARGB1665";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format18bitRGB666 -> "COLOR_Format18bitRGB666";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format19bitARGB1666 -> "COLOR_Format19bitARGB1666";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format24BitABGR6666 -> "COLOR_Format24BitABGR6666";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format24BitARGB6666 -> "COLOR_Format24BitARGB6666";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format24bitARGB1887 -> "COLOR_Format24bitARGB1887";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format24bitBGR888 -> "COLOR_Format24bitBGR888";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format24bitRGB888 -> "COLOR_Format24bitRGB888";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format25bitARGB1888 -> "COLOR_Format25bitARGB1888";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format32bitARGB8888 -> "COLOR_Format32bitARGB8888";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format32bitBGRA8888 -> "COLOR_Format32bitBGRA8888";
            case MediaCodecInfo.CodecCapabilities.COLOR_Format8bitRGB332 -> "COLOR_Format8bitRGB332";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatCbYCrY -> "COLOR_FormatCbYCrY";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatCrYCbY -> "COLOR_FormatCrYCbY";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatL16 -> "COLOR_FormatL16";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatL2 -> "COLOR_FormatL2";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatL24 -> "COLOR_FormatL24";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatL32 -> "COLOR_FormatL32";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatL4 -> "COLOR_FormatL4";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatL8 -> "COLOR_FormatL8";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatMonochrome -> "COLOR_FormatMonochrome";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatRawBayer10bit -> "COLOR_FormatRawBayer10bit";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatRawBayer8bit -> "COLOR_FormatRawBayer8bit";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatRawBayer8bitcompressed -> "COLOR_FormatRawBayer8bitcompressed";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface ->    // = OMX_COLOR_FormatAndroidOpaque(0x7F000789)
                    "COLOR_FormatSurface_COLOR_FormatAndroidOpaque";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatYCbYCr -> "COLOR_FormatYCbYCr";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatYCrYCb -> "COLOR_FormatYCrYCb";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV411PackedPlanar -> "COLOR_FormatYUV411PackedPlanar";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV411Planar -> "COLOR_FormatYUV411Planar";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420PackedPlanar -> "COLOR_FormatYUV420PackedPlanar";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420PackedSemiPlanar -> "COLOR_FormatYUV420PackedSemiPlanar";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar -> "COLOR_FormatYUV420Planar";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar -> "COLOR_FormatYUV420SemiPlanar";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV422PackedPlanar -> "COLOR_FormatYUV422PackedPlanar";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV422PackedSemiPlanar -> "COLOR_FormatYUV422PackedSemiPlanar";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV422Planar -> "COLOR_FormatYUV422Planar";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV422SemiPlanar -> "COLOR_FormatYUV422SemiPlanar";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV444Interleaved -> "COLOR_FormatYUV444Interleaved";
            case MediaCodecInfo.CodecCapabilities.COLOR_QCOM_FormatYUV420SemiPlanar ->    // = OMX_QCOM_COLOR_FormatYVU420SemiPlanar(0x7FA30C00)
                    "COLOR_QCOM_FormatYUV420SemiPlanar";
            case MediaCodecInfo.CodecCapabilities.COLOR_TI_FormatYUV420PackedSemiPlanar -> // = OMX_TI_COLOR_FormatYUV420PackedSemiPlanar(0x7F000100)
                    "COLOR_TI_FormatYUV420PackedSemiPlanar";
            case 0x6F000000 -> "OMX_COLOR_FormatKhronosExtensions";
            case MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible -> // = 0x7F420888;
                    "COLOR_FormatYUV420Flexible";
            case 0x7FA30C03 -> "OMX_QCOM_COLOR_FormatYUV420PackedSemiPlanar64x32Tile2m8ka";
            case 0x7FC00002 -> "OMX_SEC_COLOR_FormatNV12Tiled";
            case 0x7FA30C04 -> "OMX_QCOM_COLOR_FormatYUV420PackedSemiPlanar32m";
            default -> String.format(Locale.getDefault(), "COLOR_Format_Unknown(%d)", colorFormat);
        };
    }

    public static String getProfileLevelString(final String mimeType, final MediaCodecInfo.CodecProfileLevel profileLevel) {
        String result;
        if (!TextUtils.isEmpty(mimeType)) {
            if (mimeType.equalsIgnoreCase("video/avc")) {
                result = switch (profileLevel.profile) {
                    // from OMX_VIDEO_AVCPROFILETYPE
                    case MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline ->    // 0x01;
                            "AVCProfileBaseline";
                    case MediaCodecInfo.CodecProfileLevel.AVCProfileMain ->        // 0x02;
                            "AVCProfileMain";
                    case MediaCodecInfo.CodecProfileLevel.AVCProfileExtended ->    // 0x04;
                            "AVCProfileExtended";
                    case MediaCodecInfo.CodecProfileLevel.AVCProfileHigh ->        // 0x08;
                            "AVCProfileHigh";
                    case MediaCodecInfo.CodecProfileLevel.AVCProfileHigh10 ->        // 0x10;
                            "AVCProfileHigh10";
                    case MediaCodecInfo.CodecProfileLevel.AVCProfileHigh422 ->    // 0x20;
                            "AVCProfileHigh422";
                    case MediaCodecInfo.CodecProfileLevel.AVCProfileHigh444 ->    // 0x40;
                            "AVCProfileHigh444";
                    default -> "unknown profile " + profileLevel.profile;
                };
                result = switch (profileLevel.level) {
                    // from OMX_VIDEO_AVCLEVELTYPE
                    case MediaCodecInfo.CodecProfileLevel.AVCLevel1 ->        // 0x01;
                            result + ".AVCLevel1";
                    case MediaCodecInfo.CodecProfileLevel.AVCLevel1b ->        // 0x02;
                            result + ".AVCLevel1b";
                    case MediaCodecInfo.CodecProfileLevel.AVCLevel11 ->        // 0x04;
                            result + ".AVCLevel11";
                    case MediaCodecInfo.CodecProfileLevel.AVCLevel12 ->        // 0x08;
                            result + ".AVCLevel12";
                    case MediaCodecInfo.CodecProfileLevel.AVCLevel13 ->        // 0x10;
                            result + ".AVCLevel13";
                    case MediaCodecInfo.CodecProfileLevel.AVCLevel2 ->        // 0x20;
                            result + ".AVCLevel2";
                    case MediaCodecInfo.CodecProfileLevel.AVCLevel21 ->        // 0x40;
                            result + ".AVCLevel21";
                    case MediaCodecInfo.CodecProfileLevel.AVCLevel22 ->        // 0x80;
                            result + ".AVCLevel22";
                    case MediaCodecInfo.CodecProfileLevel.AVCLevel3 ->        // 0x100;
                            result + ".AVCLevel3";
                    case MediaCodecInfo.CodecProfileLevel.AVCLevel31 ->        // 0x200;
                            result + ".AVCLevel31";
                    case MediaCodecInfo.CodecProfileLevel.AVCLevel32 ->        // 0x400;
                            result + ".AVCLevel32";
                    case MediaCodecInfo.CodecProfileLevel.AVCLevel4 ->        // 0x800;
                            result + ".AVCLevel4";
                    case MediaCodecInfo.CodecProfileLevel.AVCLevel41 ->        // 0x1000;
                            result + ".AVCLevel41";
                    case MediaCodecInfo.CodecProfileLevel.AVCLevel42 ->        // 0x2000;
                            result + ".AVCLevel42";
                    case MediaCodecInfo.CodecProfileLevel.AVCLevel5 ->        // 0x4000;
                            result + ".AVCLevel5";
                    case MediaCodecInfo.CodecProfileLevel.AVCLevel51 ->        // 0x8000;
                            result + ".AVCLevel51";
                    default -> result + ".unknown level " + profileLevel.level;
                };
            } else if (mimeType.equalsIgnoreCase("video/h263")) {
                result = switch (profileLevel.profile) {
                    // from OMX_VIDEO_H263PROFILETYPE
                    case MediaCodecInfo.CodecProfileLevel.H263ProfileBaseline ->                // 0x01;
                            "H263ProfileBaseline";
                    case MediaCodecInfo.CodecProfileLevel.H263ProfileH320Coding ->            // 0x02;
                            "H263ProfileH320Coding";
                    case MediaCodecInfo.CodecProfileLevel.H263ProfileBackwardCompatible ->    // 0x04;
                            "H263ProfileBackwardCompatible";
                    case MediaCodecInfo.CodecProfileLevel.H263ProfileISWV2 ->                    // 0x08;
                            "H263ProfileISWV2";
                    case MediaCodecInfo.CodecProfileLevel.H263ProfileISWV3 ->                    // 0x10;
                            "H263ProfileISWV3";
                    case MediaCodecInfo.CodecProfileLevel.H263ProfileHighCompression ->        // 0x20;
                            "H263ProfileHighCompression";
                    case MediaCodecInfo.CodecProfileLevel.H263ProfileInternet ->                // 0x40;
                            "H263ProfileInternet";
                    case MediaCodecInfo.CodecProfileLevel.H263ProfileInterlace ->                // 0x80;
                            "H263ProfileInterlace";
                    case MediaCodecInfo.CodecProfileLevel.H263ProfileHighLatency ->            // 0x100;
                            "H263ProfileHighLatency";
                    default -> "unknown profile " + profileLevel.profile;
                };
                result = switch (profileLevel.level) {
                    // from OMX_VIDEO_H263LEVELTYPE
                    case MediaCodecInfo.CodecProfileLevel.H263Level10 ->                    // 0x01;
                            result + ".H263Level10";
                    case MediaCodecInfo.CodecProfileLevel.H263Level20 ->                    // 0x02;
                            result + ".H263Level20";
                    case MediaCodecInfo.CodecProfileLevel.H263Level30 ->                    // 0x04;
                            result + ".H263Level30";
                    case MediaCodecInfo.CodecProfileLevel.H263Level40 ->                    // 0x08;
                            result + ".H263Level40";
                    case MediaCodecInfo.CodecProfileLevel.H263Level45 ->                    // 0x10;
                            result + ".H263Level45";
                    case MediaCodecInfo.CodecProfileLevel.H263Level50 ->                    // 0x20;
                            result + ".H263Level50";
                    case MediaCodecInfo.CodecProfileLevel.H263Level60 ->                    // 0x40;
                            result + ".H263Level60";
                    case MediaCodecInfo.CodecProfileLevel.H263Level70 ->                    // 0x80;
                            result + ".H263Level70";
                    default -> result + ".unknown level " + profileLevel.level;
                };
            } else if (mimeType.equalsIgnoreCase("video/mpeg4")) {
                result = switch (profileLevel.profile) {
                    // from OMX_VIDEO_MPEG4PROFILETYPE
                    case MediaCodecInfo.CodecProfileLevel.MPEG4ProfileSimple ->            // 0x01;
                            "MPEG4ProfileSimple";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4ProfileSimpleScalable ->    // 0x02;
                            "MPEG4ProfileSimpleScalable";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4ProfileCore ->                // 0x04;
                            "MPEG4ProfileCore";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4ProfileMain ->                // 0x08;
                            "MPEG4ProfileMain";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4ProfileNbit ->                // 0x10;
                            "MPEG4ProfileNbit";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4ProfileScalableTexture ->    // 0x20;
                            "MPEG4ProfileScalableTexture";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4ProfileSimpleFace ->        // 0x40;
                            "MPEG4ProfileSimpleFace";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4ProfileSimpleFBA ->        // 0x80;
                            "MPEG4ProfileSimpleFBA";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4ProfileBasicAnimated ->    // 0x100;
                            "MPEG4ProfileBasicAnimated";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4ProfileHybrid ->            // 0x200;
                            "MPEG4ProfileHybrid";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4ProfileAdvancedRealTime ->    // 0x400;
                            "MPEG4ProfileAdvancedRealTime";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4ProfileCoreScalable ->        // 0x800;
                            "MPEG4ProfileCoreScalable";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4ProfileAdvancedCoding ->    // 0x1000;
                            "MPEG4ProfileAdvancedCoding";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4ProfileAdvancedCore ->        // 0x2000;
                            "MPEG4ProfileAdvancedCore";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4ProfileAdvancedScalable ->    // 0x4000;
                            "MPEG4ProfileAdvancedScalable";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4ProfileAdvancedSimple ->    // 0x8000;
                            "MPEG4ProfileAdvancedSimple";
                    default -> "unknown profile " + profileLevel.profile;
                };
                result = switch (profileLevel.level) {
                    // from OMX_VIDEO_MPEG4LEVELTYPE
                    case MediaCodecInfo.CodecProfileLevel.MPEG4Level0 ->            // 0x01;
                            result + ".MPEG4Level0";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4Level0b ->            // 0x02;
                            result + ".MPEG4Level0b";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4Level1 ->            // 0x04;
                            result + ".MPEG4Level1";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4Level2 ->            // 0x08;
                            result + ".MPEG4Level2";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4Level3 ->            // 0x10;
                            result + ".MPEG4Level3";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4Level4 ->            // 0x20;
                            result + ".MPEG4Level4";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4Level4a ->            // 0x40;
                            result + ".MPEG4Level4a";
                    case MediaCodecInfo.CodecProfileLevel.MPEG4Level5 ->            // 0x80;
                            result + ".MPEG4Level5";
                    default -> result + ".unknown level " + profileLevel.level;
                };
            } else if (mimeType.equalsIgnoreCase("ausio/aac")) {
                // from OMX_AUDIO_AACPROFILETYPE
                result = switch (profileLevel.level) {
                    case MediaCodecInfo.CodecProfileLevel.AACObjectMain ->        // 1;
                            "AACObjectMain";
                    case MediaCodecInfo.CodecProfileLevel.AACObjectLC ->            // 2;
                            "AACObjectLC";
                    case MediaCodecInfo.CodecProfileLevel.AACObjectSSR ->            // 3;
                            "AACObjectSSR";
                    case MediaCodecInfo.CodecProfileLevel.AACObjectLTP ->            // 4;
                            "AACObjectLTP";
                    case MediaCodecInfo.CodecProfileLevel.AACObjectHE ->            // 5;
                            "AACObjectHE";
                    case MediaCodecInfo.CodecProfileLevel.AACObjectScalable ->    // 6;
                            "AACObjectScalable";
                    case MediaCodecInfo.CodecProfileLevel.AACObjectERLC ->        // 17;
                            "AACObjectERLC";
                    case MediaCodecInfo.CodecProfileLevel.AACObjectLD ->            // 23;
                            "AACObjectLD";
                    case MediaCodecInfo.CodecProfileLevel.AACObjectHE_PS ->        // 29;
                            "AACObjectHE_PS";
                    case MediaCodecInfo.CodecProfileLevel.AACObjectELD ->            // 39;
                            "AACObjectELD";
                    default -> "profile:unknown " + profileLevel.profile;
                };
            } else if (mimeType.equalsIgnoreCase("video/vp8")) {
                // from OMX_VIDEO_VP8PROFILETYPE
                if (profileLevel.profile == MediaCodecInfo.CodecProfileLevel.VP8ProfileMain) {        // 0x01;
                    result = "VP8ProfileMain";
                } else {
                    result = "unknown profile " + profileLevel.profile;
                }
                result = switch (profileLevel.level) {
                    // from OMX_VIDEO_VP8LEVELTYPE
                    case MediaCodecInfo.CodecProfileLevel.VP8Level_Version0 ->    // 0x01;
                            result + ".VP8Level_Version0";
                    case MediaCodecInfo.CodecProfileLevel.VP8Level_Version1 ->    // 0x02;
                            result + ".VP8Level_Version1";
                    case MediaCodecInfo.CodecProfileLevel.VP8Level_Version2 ->    // 0x04;
                            result + ".VP8Level_Version2";
                    case MediaCodecInfo.CodecProfileLevel.VP8Level_Version3 ->    // 0x08;
                            result + ".VP8Level_Version3";
                    default -> result + ".unknown level" + profileLevel.level;
                };
            } else {
                result = "unknown profile " + profileLevel.profile;
            }
        } else {
            result = "mime type is null";
        }

        return result;
    }

    // 静的缓存到よ在时
    private static final List<MediaCodecInfo> sCodecList = new ArrayList<>();

    @SuppressWarnings("deprecation")
    private static void updateCodecs() {
        if (sCodecList.size() == 0) {
            // 编解码器列表获取
            final int n = MediaCodecList.getCodecCount();
            for (int i = 0; i < n; i++) {
                sCodecList.add(MediaCodecList.getCodecInfoAt(i));
            }
        }
    }

    public static int getCodecCount() {
        updateCodecs();
        return sCodecList.size();
    }

    public static List<MediaCodecInfo> getCodecs() {
        updateCodecs();
        return sCodecList;
    }

    public static MediaCodecInfo getCodecInfoAt(final int ix) {
        updateCodecs();
        return sCodecList.get(ix);
    }

    // getCapabilitiesForType非常遅い机型因有静的缓存到
    private static final HashMap<String, HashMap<MediaCodecInfo, MediaCodecInfo.CodecCapabilities>>
            sCapabilities = new HashMap<>();

    public static MediaCodecInfo.CodecCapabilities getCodecCapabilities(final MediaCodecInfo codecInfo, final String mimeType) {
        HashMap<MediaCodecInfo, MediaCodecInfo.CodecCapabilities> caps = sCapabilities.get(mimeType);
        if (caps == null) {
            caps = new HashMap<>();
            sCapabilities.put(mimeType, caps);
        }
        MediaCodecInfo.CodecCapabilities capabilities = caps.get(codecInfo);
        if (capabilities == null) {
            // XXX 通常的優先度以SC-06D以MediaCodecInfo#getCapabilitiesForType返不会来所以一時的在昇格
            Thread.currentThread().setPriority(Thread.MAX_PRIORITY);
            try {
                capabilities = codecInfo.getCapabilitiesForType(mimeType);
                caps.put(codecInfo, capabilities);
            } finally {
                // 元的優先度在戻
                Thread.currentThread().setPriority(Thread.NORM_PRIORITY);
            }
        }
        return capabilities;
    }

}
