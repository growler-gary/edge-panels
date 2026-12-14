package island.singh.edgepanel;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;

public class MedCameraActivity extends Activity {
    public static final String EXTRA_FILE = "label_file";

    private TextureView texture;
    private TextView status;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private HandlerThread thread;
    private Handler bg;
    private String cameraId;
    private int sensorOrientation;
    private boolean reading;
    private boolean ready;
    private boolean opening;
    private final java.util.concurrent.atomic.AtomicBoolean shot = new java.util.concurrent.atomic.AtomicBoolean(false);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(0xFF000000);
        getWindow().setNavigationBarColor(0xFF000000);
        String path = getIntent().getStringExtra(EXTRA_FILE);
        if (path != null) {
            File file = new File(path);
            if (MedStore.ownedPhoto(this, file)) {
                reading = true;
                setContentView(readingView());
                readFile(file);
                return;
            }
        }
        setContentView(cameraView());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (reading || texture == null) return;
        if (thread == null) {
            thread = new HandlerThread("med-camera");
            thread.start();
            bg = new Handler(thread.getLooper());
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
            status.setText("The camera needs permission. You can also choose a picture.");
            return;
        }
        if (texture.isAvailable()) openCamera();
    }

    @Override
    protected void onPause() {
        closeCamera();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (thread != null) {
            thread.quitSafely();
            thread = null;
        }
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == 1 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) openCamera();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 6 || data == null || data.getData() == null) return;
        File file = LabelReader.copyUri(this, data.getData());
        if (file == null) {
            status.setText("Could not open that picture.");
            return;
        }
        reading = true;
        readFile(file);
    }

    private View cameraView() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        texture = new TextureView(this);
        texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
                if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) openCamera();
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {}

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
                closeCamera();
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture surface) {}
        });
        root.addView(texture, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        TextView hint = label("Put the label in the frame. The photo stays on this phone.");
        hint.setGravity(Gravity.CENTER);
        hint.setBackgroundColor(0x88000000);
        hint.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        root.addView(hint, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setGravity(Gravity.CENTER_HORIZONTAL);
        bar.setBackgroundColor(0xCC000000);
        bar.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 16));
        status = label("");
        status.setGravity(Gravity.CENTER);
        TextView shutter = label("Take picture");
        shutter.setGravity(Gravity.CENTER);
        shutter.setBackground(Ui.chip(true));
        int p = Ui.dp(this, 14);
        shutter.setPadding(p, Ui.dp(this, 12), p, Ui.dp(this, 12));
        shutter.setOnClickListener(v -> capture());
        TextView choose = label("Choose a picture");
        choose.setGravity(Gravity.CENTER);
        choose.setPadding(p, Ui.dp(this, 10), p, Ui.dp(this, 4));
        choose.setOnClickListener(v -> {
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.setType("image/*");
            startActivityForResult(Intent.createChooser(pick, "Label photo"), 6);
        });
        TextView cancel = label("Cancel");
        cancel.setGravity(Gravity.CENTER);
        cancel.setTextColor(Ui.MUTED);
        cancel.setPadding(p, Ui.dp(this, 8), p, Ui.dp(this, 4));
        cancel.setOnClickListener(v -> finish());
        bar.addView(status);
        bar.addView(shutter);
        bar.addView(choose);
        bar.addView(cancel);
        root.addView(bar, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        return root;
    }

    private View readingView() {
        LinearLayout root = new LinearLayout(this);
        root.setBackgroundColor(Ui.BG);
        root.setGravity(Gravity.CENTER);
        root.setPadding(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24));
        status = label("Reading the label…\nThe photo stays on this phone.");
        status.setGravity(Gravity.CENTER);
        root.addView(status);
        return root;
    }

    private void openCamera() {
        if (reading || opening || camera != null || texture == null || !texture.isAvailable()) return;
        CameraManager manager = (CameraManager) getSystemService(CAMERA_SERVICE);
        if (manager == null) return;
        try {
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics chars = manager.getCameraCharacteristics(id);
                Integer facing = chars.get(CameraCharacteristics.LENS_FACING);
                if (facing == null || facing != CameraCharacteristics.LENS_FACING_BACK) continue;
                cameraId = id;
                Integer sensor = chars.get(CameraCharacteristics.SENSOR_ORIENTATION);
                sensorOrientation = sensor == null ? 0 : sensor;
                StreamConfigurationMap map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                if (map == null) continue;
                Size[] jpegSizes = map.getOutputSizes(ImageFormat.JPEG);
                if (jpegSizes == null || jpegSizes.length == 0) continue;
                Size jpeg = pickJpeg(jpegSizes);
                reader = ImageReader.newInstance(jpeg.getWidth(), jpeg.getHeight(), ImageFormat.JPEG, 2);
                reader.setOnImageAvailableListener(this::onImage, bg);
                if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
                opening = true;
                manager.openCamera(id, new CameraDevice.StateCallback() {
                    @Override
                    public void onOpened(CameraDevice device) {
                        opening = false;
                        camera = device;
                        runOnUiThread(() -> {
                            if (status != null) status.setText("");
                        });
                        startPreview();
                    }

                    @Override
                    public void onDisconnected(CameraDevice device) {
                        opening = false;
                        device.close();
                        if (camera == device) camera = null;
                    }

                    @Override
                    public void onError(CameraDevice device, int error) {
                        opening = false;
                        device.close();
                        if (camera == device) camera = null;
                        runOnUiThread(() -> {
                            if (status != null) status.setText("The camera did not open. Choose a picture instead.");
                        });
                    }
                }, bg);
                return;
            }
            if (status != null) status.setText("No camera was found. Choose a picture instead.");
        } catch (SecurityException | CameraAccessException e) {
            opening = false;
            if (status != null) status.setText("The camera did not open. Choose a picture instead.");
        }
    }

    private void startPreview() {
        if (camera == null || texture == null || reader == null) return;
        SurfaceTexture surfaceTexture = texture.getSurfaceTexture();
        if (surfaceTexture == null) return;
        int bufferW = texture.getWidth() > 0 ? texture.getWidth() : 640;
        int bufferH = texture.getHeight() > 0 ? texture.getHeight() : 480;
        surfaceTexture.setDefaultBufferSize(bufferW, bufferH);
        Surface preview = new Surface(surfaceTexture);
        try {
            camera.createCaptureSession(Arrays.asList(preview, reader.getSurface()), new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(CameraCaptureSession captureSession) {
                    session = captureSession;
                    try {
                        CaptureRequest.Builder req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                        req.addTarget(preview);
                        session.setRepeatingRequest(req.build(), null, bg);
                        ready = true;
                    } catch (Exception e) {
                        ready = false;
                    }
                }

                @Override
                public void onConfigureFailed(CameraCaptureSession captureSession) {
                    ready = false;
                }
            }, bg);
        } catch (CameraAccessException e) {
            ready = false;
        }
    }

    private void capture() {
        if (!ready || camera == null || session == null || reader == null || reading) {
            if (status != null && !reading) status.setText("The camera is not ready yet.");
            return;
        }
        try {
            CaptureRequest.Builder still = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            still.addTarget(reader.getSurface());
            still.set(CaptureRequest.JPEG_ORIENTATION, jpegOrientation());
            shot.set(false);
            session.capture(still.build(), null, bg);
            status.setText("Hold still…");
        } catch (CameraAccessException e) {
            status.setText("Could not take the picture. Try again.");
        }
    }

    private void onImage(ImageReader imageReader) {
        Image image = imageReader.acquireLatestImage();
        if (image == null) return;
        if (!shot.compareAndSet(false, true)) {
            image.close();
            return;
        }
        ByteBuffer buffer = image.getPlanes()[0].getBuffer();
        byte[] bytes = new byte[buffer.remaining()];
        buffer.get(bytes);
        image.close();
        File dest = MedStore.newInbox(this);
        try (FileOutputStream out = new FileOutputStream(dest)) {
            out.write(bytes);
        } catch (Exception e) {
            runOnUiThread(() -> status.setText("Could not save the photo."));
            return;
        }
        runOnUiThread(() -> {
            reading = true;
            readFile(dest);
        });
    }

    private void readFile(File file) {
        if (status != null) status.setText("Reading the label… The photo stays on this phone.");
        new Thread(() -> {
            Bitmap bitmap = LabelReader.decode(file);
            LabelReader.read(bitmap, (text, error) -> openEdit(file, text, error));
        }, "med-ocr").start();
    }

    private void openEdit(File file, String text, String error) {
        if (isFinishing()) return;
        LabelParse.Draft draft = LabelParse.parse(text);
        Intent edit = new Intent(this, MedEditActivity.class);
        edit.putExtra(MedEditActivity.EXTRA_PHOTO, file.getAbsolutePath());
        edit.putExtra(MedEditActivity.EXTRA_RAW, text == null ? "" : text);
        if (error != null) edit.putExtra(MedEditActivity.EXTRA_ERROR, error);
        edit.putExtra(MedEditActivity.EXTRA_NAME, draft.name);
        edit.putExtra(MedEditActivity.EXTRA_STRENGTH, draft.strength);
        edit.putExtra(MedEditActivity.EXTRA_DIRECTIONS, draft.directions);
        if (draft.count != null) edit.putExtra(MedEditActivity.EXTRA_COUNT, draft.count);
        if (draft.refills != null) edit.putExtra(MedEditActivity.EXTRA_REFILLS, draft.refills);
        edit.putExtra(MedEditActivity.EXTRA_PER, draft.perDose);
        edit.putExtra(MedEditActivity.EXTRA_LOOKUP, draft.name != null && !draft.name.isEmpty());
        startActivity(edit);
        finish();
    }

    private int jpegOrientation() {
        int rotation = getWindowManager().getDefaultDisplay().getRotation();
        int degrees = 0;
        if (rotation == Surface.ROTATION_90) degrees = 90;
        else if (rotation == Surface.ROTATION_180) degrees = 180;
        else if (rotation == Surface.ROTATION_270) degrees = 270;
        return (sensorOrientation + degrees) % 360;
    }

    private static Size pickJpeg(Size[] sizes) {
        Size best = sizes[0];
        long bestScore = Long.MAX_VALUE;
        for (Size s : sizes) {
            long edge = Math.max(s.getWidth(), s.getHeight());
            long score = Math.abs(edge - 1600);
            if (score < bestScore) {
                bestScore = score;
                best = s;
            }
        }
        return best;
    }

    private void closeCamera() {
        ready = false;
        opening = false;
        if (session != null) {
            try {
                session.close();
            } catch (Exception ignored) {
            }
            session = null;
        }
        if (camera != null) {
            camera.close();
            camera = null;
        }
        if (reader != null) {
            reader.close();
            reader = null;
        }
    }

    private TextView label(String value) {
        TextView tv = new TextView(this);
        tv.setText(value);
        tv.setTextColor(0xFFFFFFFF);
        tv.setTextSize(15);
        return tv;
    }
}
