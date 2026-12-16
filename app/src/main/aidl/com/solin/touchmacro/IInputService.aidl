package com.solin.touchmacro;

interface IInputService {
    void destroy() = 16777114;
    oneway void down(int id, float x, float y) = 1;
    oneway void up(int id) = 2;
    oneway void startTurbo(int id, float x, float y, float intervalMs, float holdMs, int jitter) = 3;
    oneway void runSteps(int id, in float[] data, int loop, int jitter) = 4;
    oneway void stop(int id) = 5;
    oneway void stopAll() = 6;
}
