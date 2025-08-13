package com.serenegiant.usbcameratest0;

import android.app.Activity;
import android.content.res.Configuration;
import android.hardware.usb.UsbDevice;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import android.view.SurfaceView;

/**
 * 双目摄像头主Activity
 * 实现双UVC摄像头的同时预览和管理
 */
public class DualCameraActivity extends Activity implements DualCameraManager.DualCameraCallback {
    private static final String TAG = "DualCameraActivity";
    private static final boolean DEBUG = true;

    // UI组件
    private SurfaceView mCameraViewLeft;
    private SurfaceView mCameraViewRight;
    private SurfaceView mCameraViewTop;
    private SurfaceView mCameraViewBottom;
    
    private LinearLayout mLayoutHorizontal;
    private LinearLayout mLayoutVertical;
    private LinearLayout mControlPanel;
    private LinearLayout mStatusPanel;

    private Button mBtnSwitchLayout;
    private Button mBtnConnectCameras;
    private Button mBtnStartPreview;
    private Button mBtnSyncFrames;
    private Button mBtnCapture;

    private TextView mStatusLeft;
    private TextView mStatusRight;
    private TextView mFpsInfo;
    private TextView mSyncInfo;
    private TextView mDeviceInfo;

    // 核心组件
    private DualCameraManager mDualCameraManager;

    // 状态管理
    private boolean mIsHorizontalLayout = true;
    private boolean mIsPreviewActive = false;
    private int mCurrentOrientation = Configuration.ORIENTATION_UNDEFINED;
    
    // UI更新Handler
    private Handler mUIHandler;
    
    // 统计信息更新
    private final Runnable mStatsUpdateRunnable = new Runnable() {
        @Override
        public void run() {
            updateStatsDisplay();
            mUIHandler.postDelayed(this, 1000); // 每秒更新一次
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dual_camera);
        
        if (DEBUG) Log.v(TAG, "onCreate");
        
        mUIHandler = new Handler(Looper.getMainLooper());
        
        initializeViews();
        initializeCameraManager();
        setupEventListeners();
        
        // 开始统计信息更新
        mUIHandler.post(mStatsUpdateRunnable);
    }

    /**
     * 初始化UI组件
     */
    private void initializeViews() {
        if (DEBUG) Log.v(TAG, "initializeViews");

        // 摄像头预览视图
        mCameraViewLeft = findViewById(R.id.camera_view_left);
        mCameraViewRight = findViewById(R.id.camera_view_right);
        mCameraViewTop = findViewById(R.id.camera_view_top);
        mCameraViewBottom = findViewById(R.id.camera_view_bottom);

        if (DEBUG) Log.d(TAG, "Camera views: left=" + mCameraViewLeft + ", right=" + mCameraViewRight);

        // 布局容器
        mLayoutHorizontal = findViewById(R.id.layout_horizontal);
        mLayoutVertical = findViewById(R.id.layout_vertical);
        mControlPanel = findViewById(R.id.control_panel);
        mStatusPanel = findViewById(R.id.status_panel);

        // 控制按钮
        mBtnSwitchLayout = findViewById(R.id.btn_switch_layout);
        mBtnConnectCameras = findViewById(R.id.btn_connect_cameras);
        mBtnStartPreview = findViewById(R.id.btn_start_preview);
        mBtnSyncFrames = findViewById(R.id.btn_sync_frames);
        mBtnCapture = findViewById(R.id.btn_capture);

        if (DEBUG) Log.d(TAG, "Buttons: connect=" + mBtnConnectCameras + ", preview=" + mBtnStartPreview);

        // 状态显示
        mStatusLeft = findViewById(R.id.status_left);
        mStatusRight = findViewById(R.id.status_right);
        mFpsInfo = findViewById(R.id.fps_info);
        mSyncInfo = findViewById(R.id.sync_info);
        mDeviceInfo = findViewById(R.id.device_info);

        // 获取当前屏幕方向
        mCurrentOrientation = getResources().getConfiguration().orientation;
        if (DEBUG) Log.d(TAG, "Current orientation: " + mCurrentOrientation);

        // 设置初始状态
        updateButtonStates();
    }

    /**
     * 初始化摄像头管理器
     */
    private void initializeCameraManager() {
        if (DEBUG) Log.v(TAG, "initializeCameraManager");
        
        mDualCameraManager = new DualCameraManager(this, this);
    }

    /**
     * 设置事件监听器
     */
    private void setupEventListeners() {
        if (DEBUG) Log.v(TAG, "setupEventListeners");

        if (mBtnSwitchLayout != null) {
            mBtnSwitchLayout.setOnClickListener(v -> {
                if (DEBUG) Log.v(TAG, "Switch layout clicked");
                switchLayout();
            });
        }

        if (mBtnConnectCameras != null) {
            mBtnConnectCameras.setOnClickListener(v -> {
                if (DEBUG) Log.v(TAG, "Connect cameras clicked");
                connectCameras();
            });
        }

        if (mBtnStartPreview != null) {
            mBtnStartPreview.setOnClickListener(v -> {
                if (DEBUG) Log.v(TAG, "Start preview clicked");
                togglePreview();
            });
        }

        if (mBtnSyncFrames != null) {
            mBtnSyncFrames.setOnClickListener(v -> {
                if (DEBUG) Log.v(TAG, "Sync frames clicked");
                toggleFrameSync();
            });
        }

        if (mBtnCapture != null) {
            mBtnCapture.setOnClickListener(v -> {
                if (DEBUG) Log.v(TAG, "Capture clicked");
                captureImages();
            });
        }
    }

    /**
     * 手动切换布局（用户点击按钮）
     */
    private void switchLayout() {
        if (DEBUG) Log.v(TAG, "switchLayout - manual toggle");

        // 手动切换布局模式
        mIsHorizontalLayout = !mIsHorizontalLayout;

        // 应用布局变化
        applyLayoutMode(mIsHorizontalLayout);

        Toast.makeText(this, "已手动切换到" + (mIsHorizontalLayout ? "水平" : "垂直") + "布局", Toast.LENGTH_SHORT).show();
    }

    /**
     * 应用布局模式
     */
    private void applyLayoutMode(boolean isHorizontal) {
        if (DEBUG) Log.v(TAG, "applyLayoutMode: " + (isHorizontal ? "horizontal" : "vertical"));

        if (isHorizontal) {
            // 水平布局模式
            if (mLayoutHorizontal != null && mLayoutVertical != null) {
                mLayoutHorizontal.setVisibility(View.VISIBLE);
                mLayoutVertical.setVisibility(View.GONE);
            }

            if (mBtnSwitchLayout != null) {
                mBtnSwitchLayout.setText("垂直布局");
            }

            // 重新设置预览Surface
            if (mDualCameraManager != null) {
                mDualCameraManager.setPreviewSurface(DualCameraManager.CAMERA_LEFT, mCameraViewLeft);
                mDualCameraManager.setPreviewSurface(DualCameraManager.CAMERA_RIGHT, mCameraViewRight);
            }
        } else {
            // 垂直布局模式
            if (mLayoutHorizontal != null && mLayoutVertical != null) {
                mLayoutHorizontal.setVisibility(View.GONE);
                mLayoutVertical.setVisibility(View.VISIBLE);
            }

            if (mBtnSwitchLayout != null) {
                mBtnSwitchLayout.setText("水平布局");
            }

            // 重新设置预览Surface
            if (mDualCameraManager != null) {
                mDualCameraManager.setPreviewSurface(DualCameraManager.CAMERA_LEFT, mCameraViewTop);
                mDualCameraManager.setPreviewSurface(DualCameraManager.CAMERA_RIGHT, mCameraViewBottom);
            }
        }
    }

    /**
     * 连接摄像头
     */
    private void connectCameras() {
        if (DEBUG) Log.v(TAG, "connectCameras");
        
        if (mDualCameraManager != null) {
            mDualCameraManager.startMonitoring();
            mBtnConnectCameras.setEnabled(false);
            mBtnConnectCameras.setText("正在连接...");
            
            Toast.makeText(this, "开始搜索UVC摄像头设备", Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * 切换预览状态
     */
    private void togglePreview() {
        if (DEBUG) Log.v(TAG, "togglePreview");
        
        if (mDualCameraManager != null) {
            if (mIsPreviewActive) {
                mDualCameraManager.stopPreview();
                mIsPreviewActive = false;
                mBtnStartPreview.setText("开始预览");
            } else {
                mDualCameraManager.startPreview();
                mIsPreviewActive = true;
                mBtnStartPreview.setText("停止预览");
            }
            
            updateButtonStates();
        }
    }

    /**
     * 切换帧同步
     */
    private void toggleFrameSync() {
        if (DEBUG) Log.v(TAG, "toggleFrameSync");
        
        // 帧同步在startPreview时自动启动
        Toast.makeText(this, "帧同步功能已集成在预览中", Toast.LENGTH_SHORT).show();
    }

    /**
     * 拍摄图像
     */
    private void captureImages() {
        if (DEBUG) Log.v(TAG, "captureImages");
        
        if (mDualCameraManager != null && mIsPreviewActive) {
            long timestamp = System.currentTimeMillis();
            String leftPath = "/sdcard/DCIM/left_" + timestamp + ".jpg";
            String rightPath = "/sdcard/DCIM/right_" + timestamp + ".jpg";
            
            CameraController leftController = mDualCameraManager.getCameraController(DualCameraManager.CAMERA_LEFT);
            CameraController rightController = mDualCameraManager.getCameraController(DualCameraManager.CAMERA_RIGHT);
            
            if (leftController != null) {
                leftController.captureStill(leftPath);
            }
            
            if (rightController != null) {
                rightController.captureStill(rightPath);
            }
            
            Toast.makeText(this, "双目图像已保存", Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * 更新按钮状态
     */
    private void updateButtonStates() {
        runOnUiThread(() -> {
            boolean hasCameras = mDualCameraManager != null && mDualCameraManager.getConnectedCameraCount() > 0;
            boolean allConnected = mDualCameraManager != null && mDualCameraManager.isAllCamerasConnected();
            
            mBtnStartPreview.setEnabled(hasCameras);
            mBtnSyncFrames.setEnabled(allConnected && mIsPreviewActive);
            mBtnCapture.setEnabled(mIsPreviewActive);
        });
    }

    /**
     * 更新统计显示
     */
    private void updateStatsDisplay() {
        if (mDualCameraManager == null) return;

        runOnUiThread(() -> {
            // 更新设备信息
            int connectedCount = mDualCameraManager.getConnectedCameraCount();
            mDeviceInfo.setText("设备: " + connectedCount + "/2");

            // 更新FPS信息
            CameraController leftController = mDualCameraManager.getCameraController(DualCameraManager.CAMERA_LEFT);
            CameraController rightController = mDualCameraManager.getCameraController(DualCameraManager.CAMERA_RIGHT);

            float leftFps = leftController != null ? leftController.getCurrentFps() : 0.0f;
            float rightFps = rightController != null ? rightController.getCurrentFps() : 0.0f;

            mFpsInfo.setText(String.format("FPS: %.1f/%.1f", leftFps, rightFps));

            // 更新同步信息 - 显示更详细的状态
            if (mIsPreviewActive && connectedCount >= 2) {
                mSyncInfo.setText("同步: 已启用 ✓");
                mSyncInfo.setTextColor(0xFF00FF00); // 绿色
            } else if (connectedCount >= 2) {
                mSyncInfo.setText("同步: 就绪");
                mSyncInfo.setTextColor(0xFFFFFF00); // 黄色
            } else {
                mSyncInfo.setText("同步: 未启用");
                mSyncInfo.setTextColor(0xFFFF0000); // 红色
            }
        });
    }

    // DualCameraManager.DualCameraCallback 实现
    @Override
    public void onCameraConnected(int cameraId, UsbDevice device) {
        if (DEBUG) Log.v(TAG, "onCameraConnected: cameraId=" + cameraId);
        
        runOnUiThread(() -> {
            String cameraName = (cameraId == DualCameraManager.CAMERA_LEFT) ? "左" : "右";
            Toast.makeText(this, cameraName + "摄像头已连接", Toast.LENGTH_SHORT).show();
            
            // 更新状态显示
            TextView statusView = (cameraId == DualCameraManager.CAMERA_LEFT) ? mStatusLeft : mStatusRight;
            statusView.setText("已连接");
            statusView.setTextColor(0xFF00FF00); // 绿色
            
            // 设置预览Surface
            if (mIsHorizontalLayout) {
                SurfaceView surfaceView = (cameraId == DualCameraManager.CAMERA_LEFT) ? mCameraViewLeft : mCameraViewRight;
                mDualCameraManager.setPreviewSurface(cameraId, surfaceView);
            } else {
                SurfaceView surfaceView = (cameraId == DualCameraManager.CAMERA_LEFT) ? mCameraViewTop : mCameraViewBottom;
                mDualCameraManager.setPreviewSurface(cameraId, surfaceView);
            }
            
            updateButtonStates();
            
            // 如果两个摄像头都连接了，启用连接按钮
            if (mDualCameraManager.isAllCamerasConnected()) {
                mBtnConnectCameras.setText("重新连接");
                mBtnConnectCameras.setEnabled(true);
            }
        });
    }

    @Override
    public void onCameraDisconnected(int cameraId, UsbDevice device) {
        if (DEBUG) Log.v(TAG, "onCameraDisconnected: cameraId=" + cameraId);
        
        runOnUiThread(() -> {
            String cameraName = (cameraId == DualCameraManager.CAMERA_LEFT) ? "左" : "右";
            Toast.makeText(this, cameraName + "摄像头已断开", Toast.LENGTH_SHORT).show();
            
            // 更新状态显示
            TextView statusView = (cameraId == DualCameraManager.CAMERA_LEFT) ? mStatusLeft : mStatusRight;
            statusView.setText("未连接");
            statusView.setTextColor(0xFFFF0000); // 红色
            
            updateButtonStates();
        });
    }

    @Override
    public void onCameraError(int cameraId, String error) {
        if (DEBUG) Log.e(TAG, "onCameraError: cameraId=" + cameraId + ", error=" + error);
        
        runOnUiThread(() -> {
            String cameraName = (cameraId == DualCameraManager.CAMERA_LEFT) ? "左" : "右";
            Toast.makeText(this, cameraName + "摄像头错误: " + error, Toast.LENGTH_LONG).show();
        });
    }

    @Override
    public void onFrameSynchronized(long timestamp, byte[] leftFrame, byte[] rightFrame) {
        // 这里可以处理同步的帧数据，例如进行立体视觉处理
        if (DEBUG && timestamp % 1000 < 50) { // 每秒打印一次
            Log.d(TAG, "Frame synchronized: timestamp=" + timestamp + 
                      ", leftSize=" + leftFrame.length + 
                      ", rightSize=" + rightFrame.length);
        }
    }

    @Override
    public void onStatusUpdate(String status) {
        if (DEBUG) Log.d(TAG, "Status: " + status);
        
        runOnUiThread(() -> {
            Toast.makeText(this, status, Toast.LENGTH_SHORT).show();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (DEBUG) Log.v(TAG, "onResume");
        
        if (mDualCameraManager != null) {
            mDualCameraManager.startMonitoring();
        }
    }

    @Override
    protected void onPause() {
        if (DEBUG) Log.v(TAG, "onPause");
        
        if (mDualCameraManager != null) {
            mDualCameraManager.stopPreview();
            mIsPreviewActive = false;
        }
        
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (DEBUG) Log.v(TAG, "onDestroy");

        // 停止统计更新
        mUIHandler.removeCallbacks(mStatsUpdateRunnable);

        if (mDualCameraManager != null) {
            mDualCameraManager.release();
            mDualCameraManager = null;
        }

        super.onDestroy();
    }

    /**
     * 处理屏幕旋转事件
     */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        if (DEBUG) Log.v(TAG, "onConfigurationChanged: " + newConfig.orientation);

        // 检查屏幕方向是否发生变化
        if (mCurrentOrientation != newConfig.orientation) {
            mCurrentOrientation = newConfig.orientation;

            // 根据新的屏幕方向调整布局
            adaptToOrientation(newConfig.orientation);
        }
    }

    /**
     * 根据屏幕方向调整布局
     */
    private void adaptToOrientation(int orientation) {
        if (DEBUG) Log.v(TAG, "adaptToOrientation: " + orientation);

        // 更新摄像头控制器的屏幕方向
        if (mDualCameraManager != null) {
            mDualCameraManager.updateOrientation(orientation);
        }

        switch (orientation) {
            case Configuration.ORIENTATION_LANDSCAPE:
                // 横屏模式 - 使用水平布局
                adaptToLandscape();
                break;

            case Configuration.ORIENTATION_PORTRAIT:
                // 竖屏模式 - 使用垂直布局
                adaptToPortrait();
                break;

            default:
                if (DEBUG) Log.w(TAG, "Unknown orientation: " + orientation);
                break;
        }

        // 重新绑定摄像头预览
        rebindCameraPreviews();
    }

    /**
     * 适配横屏模式
     */
    private void adaptToLandscape() {
        if (DEBUG) Log.v(TAG, "adaptToLandscape");

        // 在横屏模式下，默认使用水平布局
        mIsHorizontalLayout = true;
        applyLayoutMode(mIsHorizontalLayout);

        // 调整控制面板为水平排列
        if (mControlPanel != null) {
            mControlPanel.setOrientation(LinearLayout.HORIZONTAL);
        }

        if (DEBUG) Log.i(TAG, "Adapted to landscape mode");
    }

    /**
     * 适配竖屏模式
     */
    private void adaptToPortrait() {
        if (DEBUG) Log.v(TAG, "adaptToPortrait");

        // 在竖屏模式下，默认使用垂直布局
        mIsHorizontalLayout = false;
        applyLayoutMode(mIsHorizontalLayout);

        // 调整控制面板 - 在竖屏模式下仍使用水平布局，但按钮会自动换行
        if (mControlPanel != null) {
            mControlPanel.setOrientation(LinearLayout.HORIZONTAL);
        }

        if (DEBUG) Log.i(TAG, "Adapted to portrait mode");
    }

    /**
     * 重新绑定摄像头预览
     */
    private void rebindCameraPreviews() {
        if (DEBUG) Log.v(TAG, "rebindCameraPreviews");

        if (mDualCameraManager != null) {
            // 重新设置预览Surface
            if (mIsHorizontalLayout) {
                // 横屏模式：左右摄像头
                mDualCameraManager.setPreviewSurface(DualCameraManager.CAMERA_LEFT, mCameraViewLeft);
                mDualCameraManager.setPreviewSurface(DualCameraManager.CAMERA_RIGHT, mCameraViewRight);
            } else {
                // 竖屏模式：上下摄像头
                mDualCameraManager.setPreviewSurface(DualCameraManager.CAMERA_LEFT, mCameraViewTop);
                mDualCameraManager.setPreviewSurface(DualCameraManager.CAMERA_RIGHT, mCameraViewBottom);
            }

            if (DEBUG) Log.i(TAG, "Camera previews rebound for " + (mIsHorizontalLayout ? "landscape" : "portrait") + " mode");
        }
    }
}
