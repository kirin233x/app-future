#pragma once
#include <cstdint>
#include <functional>
#include <map>
#include <memory>
#include <string>
#include <vector>

#include <backend/DriverEnums.h>
#include <math/mat4.h>
#include <math/vec2.h>
#include <math/vec3.h>
#include <math/vec4.h>

/// 3D 场景的渲染核心（Filament），只有 C++，不含 iOS 代码：iOS 由 KRScene3DView 使用，
/// 电脑上由 tools/car-model/preview 使用（出图检查模型）。Android 的对应实现是 view/scene3d/Scene3DRenderer.kt。
class Scene3DCore {
public:
    using Bytes = std::vector<uint8_t>;

    struct Environment {
        Bytes ibl, skybox;
        float intensity = 30000;
        filament::math::float3 sunDirection{0, -1, 0}, sunColor{1, 1, 1};
        float sunIntensity = 0;
    };
    enum class Background { Skybox, Color, Transparent };
    struct Camera {
        float yaw = 0, pitch = 10, distance = 6;  // 度、度、米；yaw 0 = 正对车头，90 = 车的左侧
        filament::math::float3 target{0, 0, 0};
    };

    /// layer 为空时不上屏，用 capture 取图
    Scene3DCore(filament::backend::Backend backend, void *layer, uint32_t width, uint32_t height);
    ~Scene3DCore();
    Scene3DCore(const Scene3DCore &) = delete;

    void resize(uint32_t width, uint32_t height);
    bool loadModel(const Bytes &glb);
    void setEnvironment(const Environment &env);
    void setBackground(Background kind, filament::math::float4 linearColor);
    /// 绕 axis 转到 degrees 度；animate 为真时在后续 render 里平滑过去
    bool rotateNode(const std::string &name, filament::math::float3 axis, float degrees, bool animate);
    /// 换掉材质的底图。pixels 是 sRGB 的 RGBA，从左上角开始
    bool setTexture(const std::string &material, uint32_t width, uint32_t height, Bytes pixels);
    void setCamera(const Camera &camera);

    /// 世界坐标 → 屏幕像素（左上角为原点）；在镜头后面返回 false
    bool project(filament::math::float3 world, filament::math::float2 *out) const;
    /// 屏幕像素处是哪个节点，点空白处为空串。结果在之后某次 render 里回调
    void pick(float x, float y, std::function<void(std::string)> done);

    /// 画一帧。返回 true 表示还有动画或点选没完成，需要继续画
    bool render(double seconds);
    /// 画完并取回 RGBA 像素（从左上角开始），只用于不上屏的场景
    Bytes capture();

private:
    struct Impl;
    std::unique_ptr<Impl> _;
};
