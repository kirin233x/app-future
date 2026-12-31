#pragma once
#include <algorithm>
#include <cmath>

#include <math/vec3.h>

#include "Scene3DCore.h"

/// 绕着目标点转的镜头：拖动、缩放、松手后的惯性、自动转到指定角度。与 Android 的 view/scene3d/OrbitCamera.kt 数值一致
struct OrbitCamera {
    Scene3DCore::Camera at;
    float minDistance = 4, maxDistance = 10;

    void set(Scene3DCore::Camera next, bool animate) {
        next.pitch = std::clamp(next.pitch, kMinPitch, kMaxPitch);
        next.distance = std::clamp(next.distance, minDistance, maxDistance);
        center = next.target;
        stop();
        if (animate) {
            // 走近的那一边，不绕远路
            const float turn = std::fmod(std::fmod(next.yaw - at.yaw, 360.f) + 540.f, 360.f) - 180.f;
            goal = next;
            goal.yaw = at.yaw + turn;
            going = true;
        } else {
            at = next;
        }
        at.target = center - shift;
    }

    /// 模型移到别处，见共享层 SceneMove。镜头反着平移，模型和背景都不用动；from 为空时从现在的位置开始，seconds 为 0 直接到位
    void move(const filament::math::float3 *from, filament::math::float3 to, float seconds, bool speedUp) {
        if (from) shift = *from;
        travel = {shift, to, seconds, 0, speedUp};
        travelling = seconds > 0;
        if (!travelling) shift = to;
        at.target = center - shift;
    }

    /// 手指移动了多少点
    void drag(float dx, float dy) {
        going = false;
        at.yaw -= dx * kDegreesPerPoint;
        at.pitch = std::clamp(at.pitch + dy * kDegreesPerPoint, kMinPitch, kMaxPitch);
    }

    /// 松手时的速度，点 / 秒
    void fling(float vx, float vy) {
        spinYaw = -vx * kDegreesPerPoint;
        spinPitch = vy * kDegreesPerPoint;
    }

    void zoom(float factor) {
        going = false;
        at.distance = std::clamp(at.distance / factor, minDistance, maxDistance);
    }

    void stop() {
        spinYaw = spinPitch = 0;
        going = false;
    }

    /// 前进 dt 秒，返回是否还在动
    bool step(float dt) {
        const bool moved = travelling;
        if (travelling) {
            travel.time += dt;
            const float t = std::min(travel.time / travel.seconds, 1.f), left = 1 - t;
            const float k = travel.speedUp ? t * t * t : 1 - left * left * left;
            shift = travel.from + (travel.to - travel.from) * k;
            at.target = center - shift;
            travelling = t < 1;
        }
        return turn(dt) || moved;
    }

    bool turn(float dt) {
        if (going) {
            const float k = std::min(dt * 7, 1.f);
            at.yaw += (goal.yaw - at.yaw) * k;
            at.pitch += (goal.pitch - at.pitch) * k;
            at.distance += (goal.distance - at.distance) * k;
            going = std::abs(goal.yaw - at.yaw) >= 0.05f || std::abs(goal.pitch - at.pitch) >= 0.05f || std::abs(goal.distance - at.distance) >= 0.005f;
            return going;
        }
        if (std::abs(spinYaw) < 2 && std::abs(spinPitch) < 2) return false;
        at.yaw += spinYaw * dt;
        at.pitch = std::clamp(at.pitch + spinPitch * dt, kMinPitch, kMaxPitch);
        const float keep = std::max(1 - dt * 4, 0.f);
        spinYaw *= keep;
        spinPitch *= keep;
        return true;
    }

    /// point 朝着镜头；背对镜头的点被车身挡着，不显示标签
    bool faces(filament::math::float3 point) const {
        const float yaw = at.yaw * float(M_PI / 180), pitch = at.pitch * float(M_PI / 180);
        const filament::math::float3 direction{std::sin(yaw) * std::cos(pitch), std::sin(pitch), std::cos(yaw) * std::cos(pitch)};
        const auto out = point - at.target, to = at.target + direction * at.distance - point;
        const float size = length(out) * length(to);
        return size == 0 || dot(out, to) / size > -0.15f;
    }

private:
    // 不能钻到地面以下，也不能翻过头顶
    static constexpr float kDegreesPerPoint = 0.35f, kMinPitch = 1, kMaxPitch = 75;
    struct Travel {
        filament::math::float3 from, to;
        float seconds, time;
        bool speedUp;
    };
    filament::math::float3 center{0, 0, 0}, shift{0, 0, 0};
    Travel travel{};
    bool travelling = false;
    Scene3DCore::Camera goal;
    bool going = false;
    float spinYaw = 0, spinPitch = 0;
};
