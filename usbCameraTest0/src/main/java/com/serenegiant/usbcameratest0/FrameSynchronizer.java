package com.serenegiant.usbcameratest0;

import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 帧同步器
 * 负责同步两个摄像头的帧数据，确保立体视觉处理的准确性
 */
public class FrameSynchronizer {
    private static final String TAG = "FrameSynchronizer";
    private static final boolean DEBUG = true;

    // 同步参数
    private static final long MAX_FRAME_DELAY_MS = 50; // 最大帧延迟50ms
    private static final int MAX_QUEUE_SIZE = 10; // 最大队列大小
    private static final long SYNC_TIMEOUT_MS = 100; // 同步超时时间

    private final DualCameraManager mCameraManager;
    
    // 帧数据队列
    private final ConcurrentHashMap<Integer, ConcurrentLinkedQueue<FrameData>> mFrameQueues;
    
    // 同步线程
    private HandlerThread mSyncThread;
    private Handler mSyncHandler;
    
    // 状态管理
    private volatile boolean mIsSyncActive = false;
    private volatile long mLastSyncTime = 0;
    
    // 统计信息
    private long mSyncedFrameCount = 0;
    private long mDroppedFrameCount = 0;
    private float mSyncAccuracy = 0.0f;

    /**
     * 帧数据结构
     */
    public static class FrameData {
        public final int cameraId;
        public final long timestamp;
        public final byte[] data;
        public final long receivedTime;

        public FrameData(int cameraId, long timestamp, byte[] data) {
            this.cameraId = cameraId;
            this.timestamp = timestamp;
            this.data = data;
            this.receivedTime = System.currentTimeMillis();
        }
    }

    public FrameSynchronizer(DualCameraManager cameraManager) {
        mCameraManager = cameraManager;
        mFrameQueues = new ConcurrentHashMap<>();
        
        // 为每个摄像头创建帧队列
        mFrameQueues.put(DualCameraManager.CAMERA_LEFT, new ConcurrentLinkedQueue<>());
        mFrameQueues.put(DualCameraManager.CAMERA_RIGHT, new ConcurrentLinkedQueue<>());
        
        initializeSyncThread();
    }

    /**
     * 初始化同步线程
     */
    private void initializeSyncThread() {
        mSyncThread = new HandlerThread("FrameSync");
        mSyncThread.start();
        mSyncHandler = new Handler(mSyncThread.getLooper());
    }

    /**
     * 开始帧同步
     */
    public void startSync() {
        if (DEBUG) Log.v(TAG, "startSync");
        
        if (!mIsSyncActive) {
            mIsSyncActive = true;
            mSyncedFrameCount = 0;
            mDroppedFrameCount = 0;
            mLastSyncTime = System.currentTimeMillis();
            
            // 清空现有队列
            clearAllQueues();
            
            // 开始同步处理
            mSyncHandler.post(mSyncRunnable);
            
            if (DEBUG) Log.i(TAG, "Frame synchronization started");
        }
    }

    /**
     * 停止帧同步
     */
    public void stopSync() {
        if (DEBUG) Log.v(TAG, "stopSync");
        
        if (mIsSyncActive) {
            mIsSyncActive = false;
            
            // 停止同步处理
            mSyncHandler.removeCallbacks(mSyncRunnable);
            
            // 清空队列
            clearAllQueues();
            
            if (DEBUG) Log.i(TAG, "Frame synchronization stopped. Synced: " + mSyncedFrameCount + ", Dropped: " + mDroppedFrameCount);
        }
    }

    /**
     * 接收帧数据
     */
    public void onFrameReceived(int cameraId, long timestamp, byte[] frameData) {
        if (!mIsSyncActive) {
            return;
        }

        ConcurrentLinkedQueue<FrameData> queue = mFrameQueues.get(cameraId);
        if (queue != null) {
            // 检查队列大小，防止内存溢出
            if (queue.size() >= MAX_QUEUE_SIZE) {
                FrameData oldFrame = queue.poll();
                if (oldFrame != null) {
                    mDroppedFrameCount++;
                    if (DEBUG) Log.w(TAG, "Dropped old frame from camera " + cameraId + " (queue full)");
                }
            }
            
            // 添加新帧
            FrameData frame = new FrameData(cameraId, timestamp, frameData);
            queue.offer(frame);
            
            if (DEBUG && queue.size() > 5) {
                Log.d(TAG, "Camera " + cameraId + " queue size: " + queue.size());
            }
        }
    }

    /**
     * 同步处理Runnable
     */
    private final Runnable mSyncRunnable = new Runnable() {
        @Override
        public void run() {
            if (mIsSyncActive) {
                processSynchronization();
                
                // 继续下一次同步处理
                mSyncHandler.postDelayed(this, 16); // ~60fps
            }
        }
    };

    /**
     * 处理帧同步
     */
    private void processSynchronization() {
        ConcurrentLinkedQueue<FrameData> leftQueue = mFrameQueues.get(DualCameraManager.CAMERA_LEFT);
        ConcurrentLinkedQueue<FrameData> rightQueue = mFrameQueues.get(DualCameraManager.CAMERA_RIGHT);
        
        if (leftQueue == null || rightQueue == null) {
            return;
        }

        FrameData leftFrame = null;
        FrameData rightFrame = null;
        
        // 查找时间戳最接近的帧对
        while (!leftQueue.isEmpty() && !rightQueue.isEmpty()) {
            FrameData leftCandidate = leftQueue.peek();
            FrameData rightCandidate = rightQueue.peek();
            
            if (leftCandidate == null || rightCandidate == null) {
                break;
            }
            
            long timeDiff = Math.abs(leftCandidate.timestamp - rightCandidate.timestamp);
            
            if (timeDiff <= MAX_FRAME_DELAY_MS) {
                // 找到匹配的帧对
                leftFrame = leftQueue.poll();
                rightFrame = rightQueue.poll();
                break;
            } else {
                // 丢弃较老的帧
                if (leftCandidate.timestamp < rightCandidate.timestamp) {
                    leftQueue.poll();
                    mDroppedFrameCount++;
                    if (DEBUG) Log.d(TAG, "Dropped old left frame (time diff: " + timeDiff + "ms)");
                } else {
                    rightQueue.poll();
                    mDroppedFrameCount++;
                    if (DEBUG) Log.d(TAG, "Dropped old right frame (time diff: " + timeDiff + "ms)");
                }
            }
        }
        
        // 处理同步的帧对
        if (leftFrame != null && rightFrame != null) {
            processSynchronizedFrames(leftFrame, rightFrame);
        }
        
        // 清理超时的帧
        cleanupOldFrames();
    }

    /**
     * 处理同步的帧对
     */
    private void processSynchronizedFrames(FrameData leftFrame, FrameData rightFrame) {
        long timeDiff = Math.abs(leftFrame.timestamp - rightFrame.timestamp);
        mSyncedFrameCount++;
        
        // 更新同步精度统计
        updateSyncAccuracy(timeDiff);
        
        // 通知回调
        if (mCameraManager.mCallback != null) {
            mCameraManager.mCallback.onFrameSynchronized(
                Math.min(leftFrame.timestamp, rightFrame.timestamp),
                leftFrame.data,
                rightFrame.data
            );
        }
        
        if (DEBUG && mSyncedFrameCount % 60 == 0) { // 每60帧打印一次统计
            Log.d(TAG, String.format("Sync stats - Synced: %d, Dropped: %d, Accuracy: %.1fms", 
                mSyncedFrameCount, mDroppedFrameCount, mSyncAccuracy));
        }
    }

    /**
     * 更新同步精度统计
     */
    private void updateSyncAccuracy(long timeDiff) {
        // 使用移动平均计算同步精度
        if (mSyncAccuracy == 0.0f) {
            mSyncAccuracy = timeDiff;
        } else {
            mSyncAccuracy = mSyncAccuracy * 0.9f + timeDiff * 0.1f;
        }
    }

    /**
     * 清理超时的旧帧
     */
    private void cleanupOldFrames() {
        long currentTime = System.currentTimeMillis();
        
        for (ConcurrentLinkedQueue<FrameData> queue : mFrameQueues.values()) {
            while (!queue.isEmpty()) {
                FrameData frame = queue.peek();
                if (frame != null && (currentTime - frame.receivedTime) > SYNC_TIMEOUT_MS) {
                    queue.poll();
                    mDroppedFrameCount++;
                } else {
                    break; // 队列是按时间顺序的，后面的帧都是新的
                }
            }
        }
    }

    /**
     * 清空所有队列
     */
    private void clearAllQueues() {
        for (ConcurrentLinkedQueue<FrameData> queue : mFrameQueues.values()) {
            queue.clear();
        }
    }

    /**
     * 获取同步统计信息
     */
    public SyncStats getSyncStats() {
        return new SyncStats(mSyncedFrameCount, mDroppedFrameCount, mSyncAccuracy, mIsSyncActive);
    }

    /**
     * 同步统计信息
     */
    public static class SyncStats {
        public final long syncedFrames;
        public final long droppedFrames;
        public final float syncAccuracy;
        public final boolean isActive;

        public SyncStats(long syncedFrames, long droppedFrames, float syncAccuracy, boolean isActive) {
            this.syncedFrames = syncedFrames;
            this.droppedFrames = droppedFrames;
            this.syncAccuracy = syncAccuracy;
            this.isActive = isActive;
        }

        public float getDropRate() {
            long totalFrames = syncedFrames + droppedFrames;
            return totalFrames > 0 ? (droppedFrames * 100.0f / totalFrames) : 0.0f;
        }
    }

    /**
     * 释放资源
     */
    public void release() {
        if (DEBUG) Log.v(TAG, "release");
        
        stopSync();
        
        if (mSyncThread != null) {
            mSyncThread.quitSafely();
            try {
                mSyncThread.join(1000);
            } catch (InterruptedException e) {
                Log.w(TAG, "Interrupted while waiting for sync thread to finish");
            }
            mSyncThread = null;
            mSyncHandler = null;
        }
        
        clearAllQueues();
    }
}
