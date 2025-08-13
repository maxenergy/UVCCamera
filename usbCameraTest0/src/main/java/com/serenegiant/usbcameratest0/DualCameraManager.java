package com.serenegiant.usbcameratest0;

import android.content.Context;
import android.hardware.usb.UsbDevice;
import android.util.Log;
import android.widget.Toast;

import com.serenegiant.usb.DeviceFilter;
import com.serenegiant.usb.USBMonitor;
import com.serenegiant.usb.UVCCamera;
import android.view.SurfaceView;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 双目摄像头管理器
 * 负责管理两个UVC摄像头的连接、初始化和同步
 */
public class DualCameraManager {
    private static final String TAG = "DualCameraManager";
    private static final boolean DEBUG = true;

    // 摄像头标识
    public static final int CAMERA_LEFT = 0;
    public static final int CAMERA_RIGHT = 1;

    private final Context mContext;
    public final DualCameraCallback mCallback;
    
    // USB监控器
    private USBMonitor mUSBMonitor;
    
    // 摄像头控制器
    private final Map<Integer, CameraController> mCameraControllers;
    private final Map<String, Integer> mDeviceMapping; // USB设备路径到摄像头ID的映射
    
    // 状态管理
    private volatile boolean mIsInitialized = false;
    private volatile int mConnectedCameras = 0;
    
    // 帧同步器
    private FrameSynchronizer mFrameSynchronizer;

    public interface DualCameraCallback {
        void onCameraConnected(int cameraId, UsbDevice device);
        void onCameraDisconnected(int cameraId, UsbDevice device);
        void onCameraError(int cameraId, String error);
        void onFrameSynchronized(long timestamp, byte[] leftFrame, byte[] rightFrame);
        void onStatusUpdate(String status);
    }

    public DualCameraManager(Context context, DualCameraCallback callback) {
        mContext = context;
        mCallback = callback;
        mCameraControllers = new ConcurrentHashMap<>();
        mDeviceMapping = new HashMap<>();
        mFrameSynchronizer = new FrameSynchronizer(this);
        
        initializeUSBMonitor();
    }

    /**
     * 初始化USB监控器
     */
    private void initializeUSBMonitor() {
        if (DEBUG) Log.v(TAG, "initializeUSBMonitor");
        
        mUSBMonitor = new USBMonitor(mContext, mOnDeviceConnectListener);
        
        // 添加UVC设备过滤器 - 使用简单的过滤方式
        // final DeviceFilter filter = DeviceFilter.getDeviceFilter(mContext, R.xml.device_filter);
        // mUSBMonitor.setDeviceFilter(filter);
        
        mIsInitialized = true;
    }

    /**
     * 开始监控USB设备
     */
    public void startMonitoring() {
        if (DEBUG) Log.v(TAG, "startMonitoring");
        
        if (mUSBMonitor != null && mIsInitialized) {
            mUSBMonitor.register();
            mCallback.onStatusUpdate("开始监控USB设备");
        }
    }

    /**
     * 停止监控USB设备
     */
    public void stopMonitoring() {
        if (DEBUG) Log.v(TAG, "stopMonitoring");
        
        if (mUSBMonitor != null) {
            mUSBMonitor.unregister();
        }
        
        // 断开所有摄像头
        disconnectAllCameras();
        mCallback.onStatusUpdate("停止监控USB设备");
    }

    /**
     * 设置预览Surface
     */
    public void setPreviewSurface(int cameraId, SurfaceView surfaceView) {
        if (DEBUG) Log.v(TAG, "setPreviewSurface: cameraId=" + cameraId);

        CameraController controller = mCameraControllers.get(cameraId);
        if (controller != null) {
            controller.setPreviewSurface(surfaceView);
        }
    }

    /**
     * 开始预览
     */
    public void startPreview() {
        if (DEBUG) Log.v(TAG, "startPreview");
        
        for (CameraController controller : mCameraControllers.values()) {
            if (controller.isConnected()) {
                controller.startPreview();
            }
        }
        
        // 启动帧同步
        if (mConnectedCameras >= 2) {
            mFrameSynchronizer.startSync();
            mCallback.onStatusUpdate("双摄像头预览已启动，帧同步已开启");
        } else {
            mCallback.onStatusUpdate("预览已启动，等待第二个摄像头连接以启用同步");
        }
    }

    /**
     * 停止预览
     */
    public void stopPreview() {
        if (DEBUG) Log.v(TAG, "stopPreview");
        
        mFrameSynchronizer.stopSync();
        
        for (CameraController controller : mCameraControllers.values()) {
            controller.stopPreview();
        }
        
        mCallback.onStatusUpdate("预览已停止");
    }

    /**
     * 断开所有摄像头
     */
    private void disconnectAllCameras() {
        if (DEBUG) Log.v(TAG, "disconnectAllCameras");
        
        for (CameraController controller : mCameraControllers.values()) {
            controller.disconnect();
        }
        
        mCameraControllers.clear();
        mDeviceMapping.clear();
        mConnectedCameras = 0;
    }

    /**
     * 获取连接的摄像头数量
     */
    public int getConnectedCameraCount() {
        return mConnectedCameras;
    }

    /**
     * 检查是否所有摄像头都已连接
     */
    public boolean isAllCamerasConnected() {
        return mConnectedCameras >= 2;
    }

    /**
     * 获取摄像头控制器
     */
    public CameraController getCameraController(int cameraId) {
        return mCameraControllers.get(cameraId);
    }

    /**
     * 更新所有摄像头的屏幕方向
     */
    public void updateOrientation(int orientation) {
        if (DEBUG) Log.v(TAG, "updateOrientation: " + orientation);

        for (CameraController controller : mCameraControllers.values()) {
            if (controller != null) {
                controller.updateOrientation(orientation);
            }
        }
    }

    /**
     * USB设备连接监听器
     */
    private final USBMonitor.OnDeviceConnectListener mOnDeviceConnectListener = new USBMonitor.OnDeviceConnectListener() {
        @Override
        public void onAttach(UsbDevice device) {
            if (DEBUG) Log.v(TAG, "onAttach: " + device.getDeviceName());
            
            // 检查是否已经有足够的摄像头连接
            if (mConnectedCameras >= 2) {
                if (DEBUG) Log.w(TAG, "Already have 2 cameras connected, ignoring device: " + device.getDeviceName());
                return;
            }
            
            // 自动请求权限
            mUSBMonitor.requestPermission(device);
            mCallback.onStatusUpdate("检测到USB设备: " + device.getDeviceName());
        }

        @Override
        public void onConnect(UsbDevice device, USBMonitor.UsbControlBlock ctrlBlock, boolean createNew) {
            if (DEBUG) Log.v(TAG, "onConnect: " + device.getDeviceName());
            
            // 检查是否已经连接了这个设备
            String devicePath = device.getDeviceName();
            if (mDeviceMapping.containsKey(devicePath)) {
                if (DEBUG) Log.w(TAG, "Device already connected: " + devicePath);
                return;
            }
            
            // 分配摄像头ID
            int cameraId = assignCameraId(device);
            if (cameraId == -1) {
                if (DEBUG) Log.w(TAG, "No available camera slot for device: " + devicePath);
                return;
            }
            
            // 创建摄像头控制器
            CameraController controller = new CameraController(cameraId, device, ctrlBlock, mFrameSynchronizer);
            mCameraControllers.put(cameraId, controller);
            mDeviceMapping.put(devicePath, cameraId);
            mConnectedCameras++;
            
            // 通知回调
            mCallback.onCameraConnected(cameraId, device);
            mCallback.onStatusUpdate("摄像头 " + (cameraId == CAMERA_LEFT ? "左" : "右") + " 已连接 (" + mConnectedCameras + "/2)");
            
            if (DEBUG) Log.i(TAG, "Camera " + cameraId + " connected. Total: " + mConnectedCameras);
        }

        @Override
        public void onDisconnect(UsbDevice device, USBMonitor.UsbControlBlock ctrlBlock) {
            if (DEBUG) Log.v(TAG, "onDisconnect: " + device.getDeviceName());
            
            String devicePath = device.getDeviceName();
            Integer cameraId = mDeviceMapping.get(devicePath);
            
            if (cameraId != null) {
                CameraController controller = mCameraControllers.get(cameraId);
                if (controller != null) {
                    controller.disconnect();
                    mCameraControllers.remove(cameraId);
                }
                
                mDeviceMapping.remove(devicePath);
                mConnectedCameras--;
                
                // 通知回调
                mCallback.onCameraDisconnected(cameraId, device);
                mCallback.onStatusUpdate("摄像头 " + (cameraId == CAMERA_LEFT ? "左" : "右") + " 已断开 (" + mConnectedCameras + "/2)");
                
                if (DEBUG) Log.i(TAG, "Camera " + cameraId + " disconnected. Total: " + mConnectedCameras);
            }
        }

        @Override
        public void onDettach(UsbDevice device) {
            if (DEBUG) Log.v(TAG, "onDettach: " + device.getDeviceName());
            mCallback.onStatusUpdate("USB设备已移除: " + device.getDeviceName());
        }

        @Override
        public void onCancel(UsbDevice device) {
            if (DEBUG) Log.v(TAG, "onCancel: " + device.getDeviceName());
            mCallback.onStatusUpdate("用户取消了USB权限请求");
        }
    };

    /**
     * 为设备分配摄像头ID
     * 使用设备路径的规律来区分左右摄像头
     */
    private int assignCameraId(UsbDevice device) {
        String devicePath = device.getDeviceName();
        
        // 如果没有摄像头连接，第一个设备分配为左摄像头
        if (mConnectedCameras == 0) {
            return CAMERA_LEFT;
        }
        
        // 如果已有一个摄像头，第二个设备分配为右摄像头
        if (mConnectedCameras == 1) {
            return CAMERA_RIGHT;
        }
        
        // 已经有两个摄像头了
        return -1;
    }

    /**
     * 释放资源
     */
    public void release() {
        if (DEBUG) Log.v(TAG, "release");

        stopMonitoring();

        if (mFrameSynchronizer != null) {
            mFrameSynchronizer.release();
            mFrameSynchronizer = null;
        }

        if (mUSBMonitor != null) {
            mUSBMonitor.destroy();
            mUSBMonitor = null;
        }

        mIsInitialized = false;
    }
}
