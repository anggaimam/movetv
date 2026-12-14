package com.wiggleplay.app.pose;

import android.graphics.SurfaceTexture;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbInterface;
import android.view.Surface;

import com.herohan.uvcapp.CameraHelper;
import com.herohan.uvcapp.ICameraHelper;
import com.serenegiant.usb.IFrameCallback;
import com.serenegiant.usb.UVCCamera;

import java.nio.ByteBuffer;
import java.util.List;

/**
 * Backup camera for TVs whose system does not list USB webcams as cameras (some Google TV boxes and
 * projectors). It talks to the webcam directly over USB (UVC) and hands back NV21 pictures.
 * Only created when the normal camera list is empty, so Fire TV never loads any of this.
 * The library asks for the USB permission itself (the system "Allow this app to access the USB device" box).
 */
final class UvcCamera {

    /** Who gets the pictures. Calls come from library threads, so receivers must hop threads themselves. */
    interface Sink {
        /** The webcam is streaming at this size. */
        void onOpened(int w, int h);
        /** One NV21 picture (w*h*3/2 bytes). Only valid during the call. */
        void onFrame(ByteBuffer nv21);
        /** Something to tell the player; fatal = the webcam will not work. */
        void onMessage(String text, boolean fatal);
        /** A line for the USB log file (usb_log.txt). */
        void onLog(String line);
    }

    private static final int WANT_W = 480; // same rule as the normal camera: smallest size at least 480 wide

    private final Sink sink;
    private ICameraHelper helper;
    private SurfaceTexture tex;
    private Surface surface;
    private volatile boolean closed = false;
    private boolean selected = false;

    UvcCamera(Sink sink) { this.sink = sink; }

    /** Starts watching for a USB webcam (also one plugged in later). */
    void start() {
        sink.onMessage("Looking for a USB webcam…", false);
        helper = new CameraHelper();
        helper.setStateCallback(new ICameraHelper.StateCallback() {
            @Override public void onAttach(UsbDevice device) {
                if (closed) return;
                sink.onLog("attach " + describe(device) + " video=" + isVideo(device));
                if (!isVideo(device) || selected) return; // first webcam only
                selected = true;
                sink.onMessage("USB webcam found. Please allow access.", false);
                helper.selectDevice(device);
            }
            @Override public void onDeviceOpen(UsbDevice device, boolean isFirstOpen) {
                if (closed) return;
                sink.onLog("device open, first=" + isFirstOpen);
                com.serenegiant.usb.Size best = null;
                List<com.serenegiant.usb.Size> sizes = helper.getSupportedSizeList();
                StringBuilder sb = new StringBuilder("sizes:");
                if (sizes != null) for (com.serenegiant.usb.Size s : sizes) sb.append(' ').append(s.width).append('x').append(s.height);
                sink.onLog(sb.toString());
                if (sizes != null) {
                    for (com.serenegiant.usb.Size s : sizes) {
                        if (s.width < WANT_W) continue;
                        if (best == null || s.width * s.height < best.width * best.height) best = s;
                    }
                }
                sink.onLog("opening " + (best == null ? "default size" : best.width + "x" + best.height));
                if (best != null) helper.openCamera(best); else helper.openCamera();
            }
            @Override public void onCameraOpen(UsbDevice device) {
                if (closed) return;
                com.serenegiant.usb.Size size = helper.getPreviewSize();
                sink.onLog("camera open, preview size " + (size == null ? "null" : size.width + "x" + size.height));
                if (size == null) { sink.onMessage("USB webcam gave no picture size", true); return; }
                helper.setFrameCallback(new IFrameCallback() {
                    @Override public void onFrame(ByteBuffer frame) {
                        if (!closed) sink.onFrame(frame);
                    }
                }, UVCCamera.PIXEL_FORMAT_NV21);
                // Some versions only deliver pictures while a preview surface exists, so give it a tiny hidden one.
                tex = new SurfaceTexture(10);
                tex.setDefaultBufferSize(size.width, size.height);
                surface = new Surface(tex);
                helper.addSurface(surface, false);
                helper.startPreview();
                sink.onLog("preview started");
                sink.onOpened(size.width, size.height);
            }
            @Override public void onCameraClose(UsbDevice device) { sink.onLog("camera close"); }
            @Override public void onDeviceClose(UsbDevice device) { sink.onLog("device close"); }
            @Override public void onError(UsbDevice device, com.herohan.uvcapp.CameraException e) {
                sink.onLog("ERROR code=" + e.getCode() + " " + e);
                if (!closed) sink.onMessage("USB webcam error " + e.getCode() + " (unplug and replug it)", true);
            }
            @Override public void onDetach(UsbDevice device) {
                sink.onLog("detach");
                if (!closed && isVideo(device)) sink.onMessage("Webcam unplugged", true);
            }
            @Override public void onCancel(UsbDevice device) {
                sink.onLog("permission cancelled");
                if (!closed) sink.onMessage("USB webcam access was not allowed. Reopen Wiggle Play and choose Allow.", true);
            }
        });
    }

    /** Stops the webcam and frees it for other apps. Safe to call twice. */
    void stop() {
        closed = true;
        ICameraHelper h = helper;
        helper = null;
        if (h != null) {
            try { if (surface != null) h.removeSurface(surface); } catch (Throwable ignored) { }
            try { h.stopPreview(); } catch (Throwable ignored) { }
            try { h.closeCamera(); } catch (Throwable ignored) { }
            try { h.release(); } catch (Throwable ignored) { }
        }
        try { if (surface != null) surface.release(); } catch (Throwable ignored) { }
        try { if (tex != null) tex.release(); } catch (Throwable ignored) { }
        surface = null; tex = null;
    }

    private static String describe(UsbDevice d) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%04x:%04x class=%d/%d", d.getVendorId(), d.getProductId(), d.getDeviceClass(), d.getDeviceSubclass()));
        sb.append(" ifaces=");
        for (int i = 0; i < d.getInterfaceCount(); i++) sb.append(d.getInterface(i).getInterfaceClass()).append(',');
        return sb.toString();
    }

    /** True for a USB video device: the device itself, or any of its interfaces, is the video class. */
    static boolean isVideo(UsbDevice d) {
        if (d == null) return false;
        int c = d.getDeviceClass();
        if (c == UsbConstants.USB_CLASS_VIDEO || c == 0xEF) return true; // 14 video, 239 "miscellaneous" (webcams)
        for (int i = 0; i < d.getInterfaceCount(); i++) {
            UsbInterface in = d.getInterface(i);
            if (in.getInterfaceClass() == UsbConstants.USB_CLASS_VIDEO) return true;
        }
        return false;
    }
}
