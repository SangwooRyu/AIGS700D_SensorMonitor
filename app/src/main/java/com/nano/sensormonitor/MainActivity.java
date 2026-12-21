package com.nano.sensormonitor;

import androidx.appcompat.app.AppCompatActivity;
import androidx.collection.CircularArray;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.Response;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.StringRequest;
import com.android.volley.toolbox.Volley;
import com.opencsv.CSVWriter;

import org.apache.commons.math3.stat.correlation.PearsonsCorrelation;
import org.pytorch.IValue;
import org.pytorch.LiteModuleLoader;
import org.pytorch.Module;
import org.pytorch.Tensor;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Timer;
import java.util.TimerTask;


public class MainActivity extends AppCompatActivity {
    private SensorManager mSensorManager;
    private Sensor mAccelerometer;
    private Sensor mGyroscope;
    private Sensor mGravity;
    private SensorMonitor mSensorMonitor;
    private BatteryManager mBatteryManager;
    private PowerManager.WakeLock mWakeLock;

    private static final int PERMISSION_REQUEST_CODE = 1;

    private boolean mIsMonitoring = false;

    private int currentSelectedCategory = 0;
    //private ArrayList<String[]> accelData = new ArrayList<>();
    //private ArrayList<String[]> gyroData = new ArrayList<>();
    //private ArrayList<String[]> gravityData = new ArrayList<>();
    private CircularArray<Object[]> accelData = new CircularArray(3000);
    private CircularArray<Object[]> gyroData = new CircularArray(3000);
    private CircularArray<Object[]> gravityData = new CircularArray(3000);
    private Deque<Object[]> buffers = new ArrayDeque<>();

    private ArrayList<Integer> currents = new ArrayList<>();
    private int total_current = 0;
    private long appStartTimestamp = 0;

    private long startTimestamp = 0;
    private long stopTimestamp = 0;
    long p_startTimestamp = 0;
    long pp_startTimestamp = 0;
    int num_predictions = 0;

    // Size setting
    private long window_size = 4000000L; // in micro second, 'small': 2000000, 'medium': 4000000, 'large': 7000000
    private long chunk_size = window_size / 2; // in micro second
    String model_filename = "lite3.ptl";
    int coeff_filename = R.raw.norm_param_medium;
    int target_len = 200; //100 for small, 200 for mid, 500 for large
    double idleCurrent = 101;

    private Module module = null;

    Handler mHandler = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        if (checkPermission())
        {
            // Code for above or equal 23 API Oriented Device
            // Your Permission granted already .Do next code
        } else {
            requestPermission(); // Code for permission
        }

        mSensorMonitor = new SensorMonitor(new WeakReference<MainActivity>(this));

        mSensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        mAccelerometer = mSensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
        mGyroscope = mSensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        mGravity = mSensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY);

        mBatteryManager = (BatteryManager) getSystemService(BATTERY_SERVICE);

        mHandler = new Handler();

        Button buttonToggle = (Button)findViewById(R.id.controlButton);
        buttonToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mIsMonitoring = !mIsMonitoring;
                if (mIsMonitoring) {
                    startSensing();
                } else {
                    stopSensing();
                }
            }
        });

        try {
            module = LiteModuleLoader.load(assetFilePath(this, model_filename));
        } catch (IOException e) {
            e.printStackTrace();
        }

        PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        PowerManager.WakeLock mWakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                "MyApp::MyWakelockTag");
//        mWakeLock.acquire();  // place this where you want to acquire a wakelock
//        mWakeLock.release();  // place this where you want to release a wakelock

        appStartTimestamp = SystemClock.elapsedRealtimeNanos() / 1000L;
        Timer pw_timer = new Timer(); // set up periodic battery measurements
        long period = 2000L; // in milliseconds; 2000L = 2 sec.
        pw_timer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                int discharing_current = -mBatteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                total_current += discharing_current;
                currents.add(discharing_current);
                double duration = (double) (SystemClock.elapsedRealtimeNanos() / 1000L - appStartTimestamp) / 1000000.0;
                double avgCurrent = (double) total_current / currents.size();
                double energy =(avgCurrent - idleCurrent) * 3.8 * duration / num_predictions;
                Log.d(TAG(), "Current current: " + Integer.toString(discharing_current));
                Log.d(TAG(), "Current current avg: " + Double.toString(avgCurrent));
                Log.d(TAG(), "Current energy: " + Double.toString(energy));
            }
        }, 0L, period);
    }

    @Override
    protected void onStart() {
        super.onStart();
//        mSensorManager.registerListener(this, mAccelerometer, SensorManager.SENSOR_DELAY_FASTEST);
        Log.d(TAG(), "onStart");
    }

    @Override
    protected void onStop() {
        super.onStop();
//        mSensorManager.unregisterListener(mSensorMonitor, mAccelerometer);
        Log.d(TAG(), "onStop");
    }

    public void startSensing(){
        startTimestamp = SystemClock.elapsedRealtimeNanos() / 1000L;
        p_startTimestamp = startTimestamp;
        pp_startTimestamp = p_startTimestamp;
        mSensorManager.registerListener(mSensorMonitor, mAccelerometer, 10000, mSensorMonitor.getWorkerHandler());
        mSensorManager.registerListener(mSensorMonitor, mGyroscope, 10000, mSensorMonitor.getWorkerHandler());
        mSensorManager.registerListener(mSensorMonitor, mGravity, 10000, mSensorMonitor.getWorkerHandler());

        Timer timer = new Timer();
        TimerTask timerTask = new TimerTask() {
            @Override
            public void run() {
                //((TextView)findViewById(R.id.textPredictedCategory)).setText(String.format("%d", startTimestamp));

                Object[] res = new Object[3];

                ArrayList<Object[]> res1 = new ArrayList<>();

                while(true){
                    if (accelData.isEmpty()){
                        break;
                    }

                    Object[] e = accelData.getFirst();
                    long ts = (long) e[0];

                    if(ts > startTimestamp + chunk_size){
                        break;
                    }
                    else{
                        res1.add(e);
                        accelData.popFirst();
                    }
                }

                ArrayList<Object[]> res2 = new ArrayList<>();
                while(true){
                    if (gyroData.isEmpty()){
                        break;
                    }

                    Object[] e = gyroData.getFirst();
                    long ts = (long) e[0];

                    if(ts > startTimestamp + chunk_size){
                        break;
                    }
                    else{
                        res2.add(e);
                        gyroData.popFirst();
                    }
                }

                ArrayList<Object[]> res3 = new ArrayList<>();
                while(true){
                    if (gravityData.isEmpty()){
                        break;
                    }

                    Object[] e = gravityData.getFirst();
                    long ts = (long) e[0];

                    if(ts > startTimestamp + chunk_size){
                        break;
                    }
                    else{
                        res3.add(e);
                        gravityData.popFirst();
                    }
                }

                if(res1.isEmpty() || res2.isEmpty() || res3.isEmpty()){
                    Log.d(TAG(), "Data not available this time");
                }
                else{
                    res[0] = res1;
                    res[1] = res2;
                    res[2] = res3;

                    buffers.addLast(res);
                }
                pp_startTimestamp = p_startTimestamp;
                p_startTimestamp = startTimestamp;
                startTimestamp = SystemClock.elapsedRealtimeNanos() / 1000L;
                Log.d(TAG(), "starttime: " + Long.toString(startTimestamp));

                if(buffers.size() >= 2){
                    final Object[] o1 = buffers.removeFirst();
                    final Object[] o2 = buffers.getFirst();

                    Thread th = new Thread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                Log.d(TAG(), "Running new thread");
                                runPrediction(o1, o2, pp_startTimestamp);
                            } catch (IOException e) {
                                e.printStackTrace();
                            }
                        }
                    });
                    th.start();
                }
            }
        };
        timer.schedule(timerTask, 0, chunk_size / 1000);

        Log.d(TAG(), "Starting sensor monitoring from " + startTimestamp);
    }

    public void stopSensing(){
        stopTimestamp = SystemClock.elapsedRealtimeNanos() / 1000L;
        mSensorManager.unregisterListener(mSensorMonitor, mAccelerometer);
        mSensorManager.unregisterListener(mSensorMonitor, mGyroscope);
        mSensorManager.unregisterListener(mSensorMonitor, mGravity);
        Log.d(TAG(), "Stopping sensor monitoring at " + stopTimestamp);

        accelData.clear();
        gyroData.clear();
        gravityData.clear();
    }

    public void runPrediction(Object[] o1, Object[] o2, long startTimestamp) throws IOException {
        long latency_buf = SystemClock.elapsedRealtimeNanos() / 1000L - startTimestamp;
        int lin_size = ((ArrayList<Object[]>)o1[0]).size() + ((ArrayList<Object[]>)o2[0]).size();
        int gyro_size = ((ArrayList<Object[]>)o1[1]).size() + ((ArrayList<Object[]>)o2[1]).size();
        int gravity_size = ((ArrayList<Object[]>)o1[2]).size() + ((ArrayList<Object[]>)o2[2]).size();

        if (lin_size < target_len || gyro_size < target_len || gravity_size < target_len)
            return;

        // load array
        float[] lin_x = new float[lin_size];
        float[] lin_y = new float[lin_size];
        float[] lin_z = new float[lin_size];

        float[] gyro_x = new float[gyro_size];
        float[] gyro_y = new float[gyro_size];
        float[] gyro_z = new float[gyro_size];

        float[] gravity_x = new float[gravity_size];
        float[] gravity_y = new float[gravity_size];
        float[] gravity_z = new float[gravity_size];

        for(int i = 0; i < lin_size; i++){
            int bound = ((ArrayList<Object[]>)o1[0]).size();
            if (i < bound){
                lin_x[i] = (float) (((ArrayList<Object[]>) o1[0]).get(i))[1];
                lin_y[i] = (float) (((ArrayList<Object[]>) o1[0]).get(i))[2];
                lin_z[i] = (float) (((ArrayList<Object[]>) o1[0]).get(i))[3];
            }
            else {
                lin_x[i] = (float) (((ArrayList<Object[]>) o2[0]).get(i - bound))[1];
                lin_y[i] = (float) (((ArrayList<Object[]>) o2[0]).get(i - bound))[2];
                lin_z[i] = (float) (((ArrayList<Object[]>) o2[0]).get(i - bound))[3];
            }
        }

        for(int i = 0; i < gyro_size; i++){
            int bound = ((ArrayList<Object[]>)o1[1]).size();
            if (i < bound){
                gyro_x[i] = (float) (((ArrayList<Object[]>) o1[1]).get(i))[1];
                gyro_y[i] = (float) (((ArrayList<Object[]>) o1[1]).get(i))[2];
                gyro_z[i] = (float) (((ArrayList<Object[]>) o1[1]).get(i))[3];
            }
            else {
                gyro_x[i] = (float) (((ArrayList<Object[]>) o2[1]).get(i - bound))[1];
                gyro_y[i] = (float) (((ArrayList<Object[]>) o2[1]).get(i - bound))[2];
                gyro_z[i] = (float) (((ArrayList<Object[]>) o2[1]).get(i - bound))[3];
            }
        }

        for(int i = 0; i < gravity_size; i++){
            int bound = ((ArrayList<Object[]>)o1[2]).size();
            if (i < bound){
                gravity_x[i] = (float) (((ArrayList<Object[]>) o1[2]).get(i))[1];
                gravity_y[i] = (float) (((ArrayList<Object[]>) o1[2]).get(i))[2];
                gravity_z[i] = (float) (((ArrayList<Object[]>) o1[2]).get(i))[3];
            }
            else {
                gravity_x[i] = (float) (((ArrayList<Object[]>) o2[2]).get(i - bound))[1];
                gravity_y[i] = (float) (((ArrayList<Object[]>) o2[2]).get(i - bound))[2];
                gravity_z[i] = (float) (((ArrayList<Object[]>) o2[2]).get(i - bound))[3];
            }
        }

        InputStream is = this.getResources().openRawResource(coeff_filename);
        BufferedReader bc = new BufferedReader(new InputStreamReader(is));

        float[] coeff = new float[6];

        for (int i = 0; i < 6; i++){
            float c = Float.parseFloat(bc.readLine());

            coeff[i] = c;
        }

        // resize array to size 9 * target_len
        float[] lin_x_resized = linearInterpolate(lin_x, target_len, coeff[0], coeff[1]);
        float[] lin_y_resized = linearInterpolate(lin_y, target_len, coeff[0], coeff[1]);
        float[] lin_z_resized = linearInterpolate(lin_z, target_len, coeff[0], coeff[1]);

        float[] gravity_x_resized = linearInterpolate(gravity_x, target_len, coeff[2], coeff[3]);
        float[] gravity_y_resized = linearInterpolate(gravity_y, target_len, coeff[2], coeff[3]);
        float[] gravity_z_resized = linearInterpolate(gravity_z, target_len, coeff[2], coeff[3]);

        float[] gyro_x_resized = linearInterpolate(gyro_x, target_len, coeff[4], coeff[5]);
        float[] gyro_y_resized = linearInterpolate(gyro_y, target_len, coeff[4], coeff[5]);
        float[] gyro_z_resized = linearInterpolate(gyro_z, target_len, coeff[4], coeff[5]);

        //Log.d(TAG(), "lin_x: " + Arrays.toString(lin_x_resized));
        //Log.d(TAG(), "gyro_z: " + Arrays.toString(gravity_z_resized));
        // Log.d(TAG(), Arrays.toString(lin_z_resized));

        float[] input_arr = new float[9 * target_len];
        for (int i = 0; i < target_len; i++){
            input_arr[0 * target_len + i] = lin_x_resized[i];
            input_arr[1 * target_len + i] = lin_y_resized[i];
            input_arr[2 * target_len + i] = lin_z_resized[i];

            input_arr[3 * target_len + i] = gravity_x_resized[i];
            input_arr[4 * target_len + i] = gravity_y_resized[i];
            input_arr[5 * target_len + i] = gravity_z_resized[i];

            input_arr[6 * target_len + i] = gyro_x_resized[i];
            input_arr[7 * target_len + i] = gyro_y_resized[i];
            input_arr[8 * target_len + i] = gyro_z_resized[i];
        }
        long[] target_input_size = {1, 9, target_len};
        Tensor inputTensor = Tensor.fromBlob(input_arr, target_input_size);
        float[] cur_input = inputTensor.getDataAsFloatArray();

        // Log.d(TAG(), "Input: " + Arrays.toString(inputTensor.shape()));

        Tensor outputTensor = module.forward(IValue.from(inputTensor)).toTensor();
        float[] scores = outputTensor.getDataAsFloatArray();
        long latency_total = SystemClock.elapsedRealtimeNanos() / 1000L - startTimestamp;
        long latency_pred = latency_total - latency_buf;

        // Log.d(TAG(), "Latency: " + Long.toString(latency_buf) + ", " + Long.toString(latency_pred));

        float maxScore = -Float.MAX_VALUE;
        int maxScoreIdx = -1;
        for (int i = 0; i < scores.length; i++) {
            if (scores[i] > maxScore) {
                maxScore = scores[i];
                maxScoreIdx = i;
            }
        }

        Log.d(TAG(), "Predicted Class: " + Integer.toString(maxScoreIdx));
        num_predictions++;

        //Predicted class
        final int d = maxScoreIdx;

        HttpPostData((int) d, latency_buf, latency_pred);
        mHandler.post(new Runnable(){
            @Override
            public void run() {
                ((TextView)findViewById(R.id.textPredictedCategory)).setText(String.format("%d", (int) d));
            }
        });

        bc.close();
    }

    public void updateAccelUI(long timestamp /* millisecond */, float[] values, float freq){
        ((TextView)findViewById(R.id.textAccelX)).setText(String.format("%.3f", values[0]));
        ((TextView)findViewById(R.id.textAccelY)).setText(String.format("%.3f", values[1]));
        ((TextView)findViewById(R.id.textAccelZ)).setText(String.format("%.3f", values[2]));
        ((TextView)findViewById(R.id.textTimestampAccel)).setText(String.format("%d", timestamp));
        ((TextView)findViewById(R.id.textSampleRateAccel)).setText(String.format("%.2f", freq));

        Object[] temp = new Object[4];
        temp[0] = new Long(timestamp);
        temp[1] = new Float(values[0]);
        temp[2] = new Float(values[1]);
        temp[3] = new Float(values[2]);

        accelData.addLast(temp);
    }

    public void updateGyroUI(long timestamp /* millisecond */, float[] values, float freq){
        ((TextView)findViewById(R.id.textGyroX)).setText(String.format("%.3f", values[0]));
        ((TextView)findViewById(R.id.textGyroY)).setText(String.format("%.3f", values[1]));
        ((TextView)findViewById(R.id.textGyroZ)).setText(String.format("%.3f", values[2]));
        ((TextView)findViewById(R.id.textTimestampGyro)).setText(String.format("%d", timestamp));
        ((TextView)findViewById(R.id.textSampleRateGyro)).setText(String.format("%.2f", freq));

        Object[] temp = new Object[4];
        temp[0] = new Long(timestamp);
        temp[1] = new Float(values[0]);
        temp[2] = new Float(values[1]);
        temp[3] = new Float(values[2]);

        gyroData.addLast(temp);
    }

    public void updateGravityUI(long timestamp /* millisecond */, float[] values, float freq){
        ((TextView)findViewById(R.id.textGravityX)).setText(String.format("%.3f", values[0]));
        ((TextView)findViewById(R.id.textGravityY)).setText(String.format("%.3f", values[1]));
        ((TextView)findViewById(R.id.textGravityZ)).setText(String.format("%.3f", values[2]));
        ((TextView)findViewById(R.id.textTimestampGravity)).setText(String.format("%d", timestamp));
        ((TextView)findViewById(R.id.textSampleRateGravity)).setText(String.format("%.2f", freq));

        Object[] temp = new Object[4];
        temp[0] = new Long(timestamp);
        temp[1] = new Float(values[0]);
        temp[2] = new Float(values[1]);
        temp[3] = new Float(values[2]);

        gravityData.addLast(temp);
    }

    static public String TAG(){
        return MainActivity.class.getName() + " " + Thread.currentThread().getName();
    }

    private boolean checkPermission() {
        int result = ContextCompat.checkSelfPermission(this, android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
        if (result == PackageManager.PERMISSION_GRANTED) {
            return true;
        } else {
            return false;
        }
    }

    private void requestPermission() {

        if (ActivityCompat.shouldShowRequestPermissionRationale(this, android.Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            ActivityCompat.requestPermissions(this, new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, PERMISSION_REQUEST_CODE);

        } else {
            Toast.makeText(this, "Write External Storage permission allows us to do store images. Please allow this permission in App Settings.", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String permissions[], int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        switch (requestCode) {
            case PERMISSION_REQUEST_CODE:
                if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    Log.e("value", "Permission Granted, Now you can use local drive .");
                } else {
                    Log.e("value", "Permission Denied, You cannot use local drive .");
                }
                break;
        }
    }

    public void HttpPostData(final int activity_class, final long latency_buf, final long latency_pred) {
        // Instantiate the RequestQueue.
        RequestQueue queue = Volley.newRequestQueue(this);
        // Replace with your activity monitoring server address.
        String url = "http://example.com:5000/post_activity";

        // Request a string response from the provided URL.
        StringRequest stringRequest = new StringRequest(Request.Method.POST, url,
                new Response.Listener<String>() {
                    @Override
                    public void onResponse(String response) {
                        // Display the first 500 characters of the response string.
                        Log.d(TAG(), "On Response");
                    }
                }, new Response.ErrorListener() {
                    @Override
                    public void onErrorResponse(VolleyError error) {
                        Log.d(TAG(), "On Error");
                    }
                }
        ) {
            @Override
            public String getBodyContentType() {
                return "application/x-www-form-urlencoded; charset=UTF-8";
            }

            @Override
            protected Map<String, String> getParams(){
                Map<String, String> params = new HashMap<>();
                params.put("activity", Integer.toString(activity_class));
                params.put("latency_buf", Long.toString(latency_buf));
                params.put("latency_pred", Long.toString(latency_pred));
                params.put("latency_total", Long.toString(latency_buf + latency_pred));

                return params;
            }
        };

        // Add the request to the RequestQueue.
        queue.add(stringRequest);
    }

    /**
     * Copies specified asset to the file in /files app directory and returns this file absolute path.
     *
     * @return absolute file path
     */
    public static String assetFilePath(Context context, String assetName) throws IOException {
        File file = new File(context.getFilesDir(), assetName);
        if (file.exists() && file.length() > 0) {
            return file.getAbsolutePath();
        }

        try (InputStream is = context.getAssets().open(assetName)) {
            try (OutputStream os = new FileOutputStream(file)) {
                byte[] buffer = new byte[4 * 1024];
                int read;
                while ((read = is.read(buffer)) != -1) {
                    os.write(buffer, 0, read);
                }
                os.flush();
            }
            return file.getAbsolutePath();
        }
    }

    public float[] linearInterpolate(float[] arr, int new_size, float a, float b){
        int length = arr.length;
        float[] res = new float[new_size];
        float ratio = ((float) (length - 1)) / new_size;
        int offset = 0;
        int x, index;
        float A, B, val;
        float diff;

        for (int i = 0; i < new_size; i++){
            x = (int) (ratio * i);
            diff = (ratio * i) - x;
            index = x;

            A = arr[index];
            B = arr[index + 1];

            val = (float) (A * (1 - diff) + B * diff);

            res[offset++] = a * val + b;
        }

        return res;
    }
}