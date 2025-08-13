package com.serenegiant.usbcameratest0;

import android.hardware.usb.UsbDevice;
import android.util.Log;

import com.serenegiant.usb.IFrameCallback;
import com.serenegiant.usb.USBMonitor;
import com.serenegiant.usb.UVCCamera;
import android.view.Surface;
import android.view.SurfaceView;
import android.content.res.Configuration;

import java.nio.ByteBuffer;

/**
 * 单个摄像头控制器
 * 封装单个UVC摄像头的所有操作
 */
public class CameraController {
    private static final String TAG = "CameraController";
    private static final boolean DEBUG = true;

    // 预览尺寸配置
    private static final int LANDSCAPE_WIDTH = 640;
    private static final int LANDSCAPE_HEIGHT = 480;
    private static final int PORTRAIT_WIDTH = 480;
    private static final int PORTRAIT_HEIGHT = 640;

    private final int mCameraId;
    private final UsbDevice mDevice;
    private final USBMonitor.UsbControlBlock mCtrlBlock;
    private final FrameSynchronizer mFrameSynchronizer;

    private UVCCamera mUVCCamera;
    private SurfaceView mSurfaceView;
    private Surface mPreviewSurface;

    private volatile boolean mIsConnected = false;
    private volatile boolean mIsPreviewActive = false;

    // 屏幕方向和预览配置
    private int mCurrentOrientation = Configuration.ORIENTATION_UNDEFINED;
    private int mPreviewWidth = LANDSCAPE_WIDTH;
    private int mPreviewHeight = LANDSCAPE_HEIGHT;

    // 帧统计
    private long mFrameCount = 0;
    private long mLastFpsTime = 0;
    private float mCurrentFps = 0.0f;

    public CameraController(int cameraId, UsbDevice device, USBMonitor.UsbControlBlock ctrlBlock, FrameSynchronizer frameSynchronizer) {
        mCameraId = cameraId;
        mDevice = device;
        mCtrlBlock = ctrlBlock;
        mFrameSynchronizer = frameSynchronizer;
        
        initializeCamera();
    }

    /**
     * 初始化摄像头
     */
    private void initializeCamera() {
        if (DEBUG) Log.v(TAG, "initializeCamera: cameraId=" + mCameraId);
        
        try {
            mUVCCamera = new UVCCamera();
            mUVCCamera.open(mCtrlBlock);
            
            if (DEBUG) {
                String supportedSizes = mUVCCamera.getSupportedSize();
                Log.i(TAG, "Camera " + mCameraId + " supportedSize: " + supportedSizes);
            }
            
            // 设置预览参数 - 使用动态尺寸
            setPreviewSizeForOrientation(mCurrentOrientation);
            
            // 设置帧回调
            mUVCCamera.setFrameCallback(mFrameCallback, UVCCamera.PIXEL_FORMAT_RAW);
            
            mIsConnected = true;
            if (DEBUG) Log.i(TAG, "Camera " + mCameraId + " initialized successfully");
            
        } catch (Exception e) {
            Log.e(TAG, "Failed to initialize camera " + mCameraId, e);
            if (mUVCCamera != null) {
                try {
                    mUVCCamera.destroy();
                } catch (Exception ex) {
                    Log.e(TAG, "Error destroying camera after failed initialization", ex);
                }
                mUVCCamera = null;
            }
            mIsConnected = false;
        }
    }

    /**
     * 设置预览Surface
     */
    public void setPreviewSurface(SurfaceView surfaceView) {
        if (DEBUG) Log.v(TAG, "setPreviewSurface: cameraId=" + mCameraId);

        mSurfaceView = surfaceView;

        if (surfaceView != null) {
            mPreviewSurface = surfaceView.getHolder().getSurface();
            if (mUVCCamera != null && mPreviewSurface != null) {
                mUVCCamera.setPreviewDisplay(mPreviewSurface);
            }
        }
    }

    /**
     * 开始预览
     */
    public void startPreview() {
        if (DEBUG) Log.v(TAG, "startPreview: cameraId=" + mCameraId);
        
        if (mUVCCamera != null && mIsConnected && !mIsPreviewActive) {
            try {
                mUVCCamera.startPreview();
                mIsPreviewActive = true;
                mFrameCount = 0;
                mLastFpsTime = System.currentTimeMillis();
                
                if (DEBUG) Log.i(TAG, "Preview started for camera " + mCameraId);
            } catch (Exception e) {
                Log.e(TAG, "Failed to start preview for camera " + mCameraId, e);
            }
        }
    }

    /**
     * 停止预览
     */
    public void stopPreview() {
        if (DEBUG) Log.v(TAG, "stopPreview: cameraId=" + mCameraId);
        
        if (mUVCCamera != null && mIsPreviewActive) {
            try {
                mUVCCamera.stopPreview();
                mIsPreviewActive = false;
                
                if (DEBUG) Log.i(TAG, "Preview stopped for camera " + mCameraId);
            } catch (Exception e) {
                Log.e(TAG, "Failed to stop preview for camera " + mCameraId, e);
            }
        }
    }

    /**
     * 断开摄像头连接
     */
    public void disconnect() {
        if (DEBUG) Log.v(TAG, "disconnect: cameraId=" + mCameraId);
        
        stopPreview();
        
        if (mUVCCamera != null) {
            try {
                mUVCCamera.close();
                mUVCCamera.destroy();
                if (DEBUG) Log.i(TAG, "Camera " + mCameraId + " disconnected successfully");
            } catch (Exception e) {
                Log.e(TAG, "Error disconnecting camera " + mCameraId, e);
            } finally {
                mUVCCamera = null;
                mIsConnected = false;
            }
        }
    }

    /**
     * 帧回调处理
     */
    private final IFrameCallback mFrameCallback = new IFrameCallback() {
        @Override
        public void onFrame(ByteBuffer frame) {
            if (frame != null && mFrameSynchronizer != null) {
                // 更新帧统计
                updateFrameStats();
                
                // 将帧数据传递给同步器
                byte[] frameData = new byte[frame.remaining()];
                frame.get(frameData);
                frame.rewind(); // 重置buffer位置以供其他用途
                
                mFrameSynchronizer.onFrameReceived(mCameraId, System.currentTimeMillis(), frameData);
            }
        }
    };

    /**
     * 更新帧率统计
     */
    private void updateFrameStats() {
        mFrameCount++;
        long currentTime = System.currentTimeMillis();
        
        if (currentTime - mLastFpsTime >= 1000) { // 每秒更新一次FPS
            mCurrentFps = mFrameCount * 1000.0f / (currentTime - mLastFpsTime);
            mFrameCount = 0;
            mLastFpsTime = currentTime;
            
            if (DEBUG && mCurrentFps > 0) {
                Log.d(TAG, "Camera " + mCameraId + " FPS: " + String.format("%.1f", mCurrentFps));
            }
        }
    }

    /**
     * 拍照
     */
    public void captureStill(String filePath) {
        if (DEBUG) Log.v(TAG, "captureStill: cameraId=" + mCameraId + ", path=" + filePath);

        if (mUVCCamera != null && mIsPreviewActive) {
            try {
                // UVCCamera doesn't have captureStill method, we'll implement frame capture later
                if (DEBUG) Log.i(TAG, "Still image capture requested for camera " + mCameraId);
                // TODO: Implement frame capture from preview
            } catch (Exception e) {
                Log.e(TAG, "Failed to capture still image for camera " + mCameraId, e);
            }
        }
    }

    // Getter methods
    public int getCameraId() {
        return mCameraId;
    }

    public UsbDevice getDevice() {
        return mDevice;
    }

    public boolean isConnected() {
        return mIsConnected;
    }

    public boolean isPreviewActive() {
        return mIsPreviewActive;
    }

    public float getCurrentFps() {
        return mCurrentFps;
    }

    public UVCCamera getUVCCamera() {
        return mUVCCamera;
    }

    /**
     * 获取摄像头信息
     */
    public String getCameraInfo() {
        if (mDevice != null) {
            return String.format("Camera %d: %s (VID:%04X PID:%04X)", 
                mCameraId, 
                mDevice.getDeviceName(),
                mDevice.getVendorId(),
                mDevice.getProductId());
        }
        return "Camera " + mCameraId + ": Not connected";
    }

    /**
     * 根据屏幕方向设置预览尺寸
     */
    private void setPreviewSizeForOrientation(int orientation) {
        if (DEBUG) Log.v(TAG, "setPreviewSizeForOrientation: " + orientation);

        // 根据屏幕方向选择预览尺寸
        switch (orientation) {
            case Configuration.ORIENTATION_LANDSCAPE:
                mPreviewWidth = LANDSCAPE_WIDTH;
                mPreviewHeight = LANDSCAPE_HEIGHT;
                break;

            case Configuration.ORIENTATION_PORTRAIT:
                mPreviewWidth = PORTRAIT_WIDTH;
                mPreviewHeight = PORTRAIT_HEIGHT;
                break;

            default:
                // 默认使用横屏尺寸
                mPreviewWidth = LANDSCAPE_WIDTH;
                mPreviewHeight = LANDSCAPE_HEIGHT;
                break;
        }

        if (DEBUG) Log.d(TAG, "Camera " + mCameraId + " preview size: " + mPreviewWidth + "x" + mPreviewHeight);

        // 应用预览尺寸设置
        applyPreviewSize();
    }

    /**
     * 应用预览尺寸设置
     */
    private void applyPreviewSize() {
        if (mUVCCamera == null) return;

        try {
            mUVCCamera.setPreviewSize(
                mPreviewWidth,
                mPreviewHeight,
                UVCCamera.FRAME_FORMAT_MJPEG
            );
            if (DEBUG) Log.i(TAG, "Camera " + mCameraId + " preview size set to " + mPreviewWidth + "x" + mPreviewHeight + " (MJPEG)");
        } catch (IllegalArgumentException e) {
            if (DEBUG) Log.w(TAG, "MJPEG not supported, falling back to YUV");
            try {
                mUVCCamera.setPreviewSize(
                    mPreviewWidth,
                    mPreviewHeight,
                    UVCCamera.DEFAULT_PREVIEW_MODE
                );
                if (DEBUG) Log.i(TAG, "Camera " + mCameraId + " preview size set to " + mPreviewWidth + "x" + mPreviewHeight + " (YUV)");
            } catch (IllegalArgumentException e1) {
                Log.e(TAG, "Failed to set preview size for camera " + mCameraId, e1);
                // 回退到默认尺寸
                try {
                    mUVCCamera.setPreviewSize(
                        UVCCamera.DEFAULT_PREVIEW_WIDTH,
                        UVCCamera.DEFAULT_PREVIEW_HEIGHT,
                        UVCCamera.DEFAULT_PREVIEW_MODE
                    );
                    if (DEBUG) Log.w(TAG, "Camera " + mCameraId + " using default preview size");
                } catch (Exception e2) {
                    Log.e(TAG, "Failed to set default preview size for camera " + mCameraId, e2);
                }
            }
        }
    }

    /**
     * 更新屏幕方向
     */
    public void updateOrientation(int orientation) {
        if (DEBUG) Log.v(TAG, "updateOrientation: " + orientation + " (current: " + mCurrentOrientation + ")");

        if (mCurrentOrientation != orientation) {
            mCurrentOrientation = orientation;

            // 如果摄像头已连接，重新设置预览尺寸
            if (mIsConnected && mUVCCamera != null) {
                setPreviewSizeForOrientation(orientation);

                // 如果预览正在进行，重启预览以应用新的尺寸
                if (mIsPreviewActive) {
                    restartPreview();
                }
            }
        }
    }

    /**
     * 重启预览
     */
    private void restartPreview() {
        if (DEBUG) Log.v(TAG, "restartPreview: cameraId=" + mCameraId);

        if (mUVCCamera != null && mIsPreviewActive) {
            try {
                // 停止当前预览
                mUVCCamera.stopPreview();

                // 短暂延迟
                Thread.sleep(50);

                // 重新开始预览
                mUVCCamera.startPreview();

                if (DEBUG) Log.i(TAG, "Preview restarted for camera " + mCameraId);
            } catch (Exception e) {
                Log.e(TAG, "Failed to restart preview for camera " + mCameraId, e);
            }
        }
    }

    /**
     * 获取当前预览尺寸
     */
    public String getPreviewSize() {
        return mPreviewWidth + "x" + mPreviewHeight;
    }

    /**
     * 设置摄像头参数
     */
    public void setCameraParams(int brightness, int contrast, int saturation) {
        if (mUVCCamera != null && mIsConnected) {
            try {
                // 这里可以设置摄像头的各种参数
                // mUVCCamera.setBrightness(brightness);
                // mUVCCamera.setContrast(contrast);
                // mUVCCamera.setSaturation(saturation);

                if (DEBUG) Log.d(TAG, "Camera " + mCameraId + " params updated");
            } catch (Exception e) {
                Log.e(TAG, "Failed to set camera params for camera " + mCameraId, e);
            }
        }
    }
}
