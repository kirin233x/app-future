#include "Scene3DCore.h"

#include <algorithm>
#include <cmath>

#include <filament/Camera.h>
#include <filament/ColorGrading.h>
#include <filament/Engine.h>
#include <filament/IndirectLight.h>
#include <filament/LightManager.h>
#include <filament/MaterialInstance.h>
#include <filament/Renderer.h>
#include <filament/Scene.h>
#include <filament/Skybox.h>
#include <filament/SwapChain.h>
#include <filament/Texture.h>
#include <filament/TextureSampler.h>
#include <filament/ToneMapper.h>
#include <filament/TransformManager.h>
#include <filament/View.h>
#include <filament/Viewport.h>
#include <gltfio/AssetLoader.h>
#include <gltfio/FilamentAsset.h>
#include <gltfio/MaterialProvider.h>
#include <gltfio/ResourceLoader.h>
#include <gltfio/TextureProvider.h>
#include <gltfio/materials/uberarchive.h>
#include <ktxreader/Ktx1Reader.h>
#include <utils/EntityManager.h>
#include <utils/NameComponentManager.h>

using namespace filament;
using namespace filament::math;
using utils::Entity;

namespace {
constexpr double kFov = 32;          // 竖直视角，小一点更像长焦，车不变形
constexpr double kTurnSeconds = 0.7; // 开合一次的时长
constexpr float kDegrees = float(M_PI / 180);

struct Turn {
    float3 axis;
    float from, to, now;
    double start;
    mat4f rest; // 模型里的初始位置
};
} // namespace

struct Scene3DCore::Impl {
    Engine *engine;
    SwapChain *swapChain;
    Renderer *renderer;
    Scene *scene;
    View *view;
    Entity cameraEntity, sun;
    filament::Camera *camera;
    ColorGrading *grading;
    gltfio::MaterialProvider *materials;
    utils::NameComponentManager *names;
    gltfio::AssetLoader *loader;
    gltfio::TextureProvider *images;
    gltfio::FilamentAsset *asset = nullptr;
    IndirectLight *light = nullptr;
    Skybox *sky = nullptr, *plain = nullptr;
    Texture *iblTexture = nullptr, *skyTexture = nullptr;
    std::map<std::string, Texture *> textures;
    std::map<std::string, Turn> turns;
    uint32_t width, height;
    Scene3DCore::Background background = Scene3DCore::Background::Transparent;
    float4 color{0, 0, 0, 0};
    int picking = 0;
    double now = 0;

    MaterialInstance *material(const std::string &name) {
        if (!asset) return nullptr;
        auto *instance = asset->getInstance();
        for (size_t i = 0; i < instance->getMaterialInstanceCount(); i++) {
            auto *m = instance->getMaterialInstances()[i];
            if (name == m->getName()) return m;
        }
        return nullptr;
    }

    void applyBackground() {
        using B = Scene3DCore::Background;
        const bool transparent = background == B::Transparent;
        view->setBlendMode(transparent ? BlendMode::TRANSLUCENT : BlendMode::OPAQUE);
        Renderer::ClearOptions clear;
        clear.clear = true;
        clear.clearColor = {0, 0, 0, transparent ? 0 : 1};
        renderer->setClearOptions(clear);
        if (background == B::Color) plain->setColor(color);
        scene->setSkybox(background == B::Skybox ? sky : background == B::Color ? plain : nullptr);
    }

    void dropEnvironment() {
        scene->setIndirectLight(nullptr);
        scene->setSkybox(nullptr);
        if (light) engine->destroy(light);
        if (sky) engine->destroy(sky);
        if (iblTexture) engine->destroy(iblTexture);
        if (skyTexture) engine->destroy(skyTexture);
        light = nullptr;
        sky = nullptr;
        iblTexture = skyTexture = nullptr;
    }

    void dropModel() {
        if (!asset) return;
        scene->removeEntities(asset->getEntities(), asset->getEntityCount());
        loader->destroyAsset(asset);
        asset = nullptr;
        for (auto &t : textures) engine->destroy(t.second);
        textures.clear();
        turns.clear();
    }

    void apply(const std::string &name, const Turn &turn) {
        auto &tm = engine->getTransformManager();
        tm.setTransform(tm.getInstance(asset->getFirstEntityByName(name.c_str())), turn.rest * mat4f::rotation(turn.now * kDegrees, turn.axis));
    }
};

Scene3DCore::Scene3DCore(backend::Backend backend, void *layer, uint32_t width, uint32_t height) : _(new Impl) {
    auto &s = *_;
    s.width = width;
    s.height = height;
    s.engine = Engine::create(backend);
    s.swapChain = layer ? s.engine->createSwapChain(layer, SwapChain::CONFIG_TRANSPARENT)
                        : s.engine->createSwapChain(width, height, SwapChain::CONFIG_TRANSPARENT);
    s.renderer = s.engine->createRenderer();
    s.scene = s.engine->createScene();
    s.view = s.engine->createView();
    s.cameraEntity = utils::EntityManager::get().create();
    s.camera = s.engine->createCamera(s.cameraEntity);
    s.view->setScene(s.scene);
    s.view->setCamera(s.camera);
    // 这条曲线不改变饱和度，涂装上去的颜色和原图一致
    PBRNeutralToneMapper toneMapper;
    s.grading = ColorGrading::Builder().toneMapper(&toneMapper).build(*s.engine);
    s.view->setColorGrading(s.grading);
    s.view->setMultiSampleAntiAliasingOptions({.enabled = true, .sampleCount = 4});
    s.plain = Skybox::Builder().color({0, 0, 0, 1}).build(*s.engine);
    s.sun = utils::EntityManager::get().create();

    s.materials = gltfio::createUbershaderProvider(s.engine, UBERARCHIVE_DEFAULT_DATA, UBERARCHIVE_DEFAULT_SIZE);
    s.names = new utils::NameComponentManager(utils::EntityManager::get());
    s.loader = gltfio::AssetLoader::create({.engine = s.engine, .materials = s.materials, .names = s.names});
    s.images = gltfio::createStbProvider(s.engine);
    resize(width, height);
    s.applyBackground();
}

Scene3DCore::~Scene3DCore() {
    auto &s = *_;
    s.dropModel();
    s.dropEnvironment();
    s.materials->destroyMaterials();
    delete s.materials;
    delete s.images;
    gltfio::AssetLoader::destroy(&s.loader);
    delete s.names;
    s.engine->destroy(s.sun);
    s.engine->destroy(s.plain);
    s.engine->destroy(s.grading);
    s.engine->destroy(s.view);
    s.engine->destroy(s.scene);
    s.engine->destroyCameraComponent(s.cameraEntity);
    s.engine->destroy(s.renderer);
    s.engine->destroy(s.swapChain);
    utils::EntityManager::get().destroy(s.cameraEntity);
    utils::EntityManager::get().destroy(s.sun);
    Engine::destroy(&s.engine);
}

void Scene3DCore::resize(uint32_t width, uint32_t height) {
    _->width = std::max(1u, width);
    _->height = std::max(1u, height);
    _->view->setViewport({0, 0, _->width, _->height});
    // 画面比 1.3:1 更窄时放宽视角，保证车头车尾都在画面里
    const double aspect = double(_->width) / _->height;
    const double fov = 2 * std::atan(std::tan(kFov / 2 * M_PI / 180) * std::max(1.0, 1.3 / aspect)) * 180 / M_PI;
    _->camera->setProjection(fov, aspect, 0.1, 100);
}

bool Scene3DCore::loadModel(const Bytes &glb) {
    auto &s = *_;
    s.dropModel();
    s.asset = s.loader->createAsset(glb.data(), uint32_t(glb.size()));
    if (!s.asset) return false;
    gltfio::ResourceLoader resources({.engine = s.engine, .normalizeSkinningWeights = false});
    resources.addTextureProvider("image/png", s.images);
    resources.addTextureProvider("image/jpeg", s.images);
    if (!resources.loadResources(s.asset)) return false;
    s.asset->releaseSourceData();
    s.scene->addEntities(s.asset->getEntities(), s.asset->getEntityCount());
    return true;
}

void Scene3DCore::setEnvironment(const Environment &env) {
    auto &s = *_;
    s.dropEnvironment();
    // bundle 由 createTexture 在上传完成后释放，球谐系数要先取出来
    auto *ibl = new image::Ktx1Bundle(env.ibl.data(), uint32_t(env.ibl.size()));
    auto *sky = new image::Ktx1Bundle(env.skybox.data(), uint32_t(env.skybox.size()));
    float3 sh[9];
    ibl->getSphericalHarmonics(sh);
    s.iblTexture = ktxreader::Ktx1Reader::createTexture(s.engine, ibl, false);
    s.skyTexture = ktxreader::Ktx1Reader::createTexture(s.engine, sky, false);
    s.light = IndirectLight::Builder().reflections(s.iblTexture).irradiance(3, sh).intensity(env.intensity).build(*s.engine);
    s.sky = Skybox::Builder().environment(s.skyTexture).build(*s.engine);
    s.scene->setIndirectLight(s.light);

    s.scene->remove(s.sun);
    s.engine->getLightManager().destroy(s.sun);
    if (env.sunIntensity > 0) {
        LightManager::Builder(LightManager::Type::DIRECTIONAL)
            .color(env.sunColor)
            .intensity(env.sunIntensity)
            .direction(normalize(env.sunDirection))
            .castShadows(false)
            .build(*s.engine, s.sun);
        s.scene->addEntity(s.sun);
    }
    s.applyBackground();
}

void Scene3DCore::setBackground(Background kind, float4 linearColor) {
    _->background = kind;
    _->color = linearColor;
    _->applyBackground();
}

bool Scene3DCore::rotateNode(const std::string &name, float3 axis, float degrees, bool animate) {
    auto &s = *_;
    if (!s.asset) return false;
    auto entity = s.asset->getFirstEntityByName(name.c_str());
    if (entity.isNull()) return false;
    auto &tm = s.engine->getTransformManager();
    auto it = s.turns.find(name);
    if (it == s.turns.end()) it = s.turns.emplace(name, Turn{axis, 0, 0, 0, 0, tm.getTransform(tm.getInstance(entity))}).first;
    Turn &turn = it->second;
    turn.axis = normalize(axis);
    turn.from = turn.now;
    turn.to = degrees;
    turn.start = s.now;
    if (!animate) turn.from = turn.now = degrees;
    s.apply(name, turn);
    return true;
}

bool Scene3DCore::setTexture(const std::string &material, uint32_t width, uint32_t height, Bytes pixels) {
    auto &s = *_;
    auto *m = s.material(material);
    if (!m || pixels.size() != size_t(width) * height * 4) return false;
    auto *&texture = s.textures[material];
    if (texture && (texture->getWidth() != width || texture->getHeight() != height)) {
        s.engine->flushAndWait();
        s.engine->destroy(texture);
        texture = nullptr;
    }
    if (!texture) {
        texture = Texture::Builder()
                      .width(width)
                      .height(height)
                      .levels(uint8_t(std::floor(std::log2(std::max(width, height))) + 1))
                      .sampler(Texture::Sampler::SAMPLER_2D)
                      .format(Texture::InternalFormat::SRGB8_A8)
                      .usage(Texture::Usage::DEFAULT | Texture::Usage::GEN_MIPMAPPABLE)
                      .build(*s.engine);
        TextureSampler sampler(TextureSampler::MinFilter::LINEAR_MIPMAP_LINEAR, TextureSampler::MagFilter::LINEAR);
        sampler.setAnisotropy(8);
        m->setParameter("baseColorMap", texture, sampler);
    }
    auto *owned = new Bytes(std::move(pixels));
    texture->setImage(*s.engine, 0, Texture::PixelBufferDescriptor(owned->data(), owned->size(), Texture::Format::RGBA, Texture::Type::UBYTE,
        [](void *, size_t, void *user) { delete static_cast<Bytes *>(user); }, owned));
    texture->generateMipmaps(*s.engine);
    return true;
}

void Scene3DCore::setCamera(const Camera &c) {
    const float yaw = c.yaw * kDegrees, pitch = c.pitch * kDegrees;
    const float3 direction{std::sin(yaw) * std::cos(pitch), std::sin(pitch), std::cos(yaw) * std::cos(pitch)};
    _->camera->lookAt(c.target + direction * c.distance, c.target);
    _->camera->setExposure(16.0f, 1.0f / 125.0f, 100.0f);
}

bool Scene3DCore::project(float3 world, float2 *out) const {
    const double4 clip = _->camera->getProjectionMatrix() * (_->camera->getViewMatrix() * double4(world, 1));
    if (clip.w <= 0) return false;
    out->x = float((clip.x / clip.w * 0.5 + 0.5) * _->width);
    out->y = float((0.5 - clip.y / clip.w * 0.5) * _->height);
    return true;
}

void Scene3DCore::pick(float x, float y, std::function<void(std::string)> done) {
    auto &s = *_;
    if (x < 0 || y < 0 || x >= s.width || y >= s.height) return done("");
    s.picking++;
    auto *callback = new std::function<void(std::string)>(std::move(done));
    s.view->pick(uint32_t(x), s.height - 1 - uint32_t(y), [this, callback](View::PickingQueryResult const &result) {
        _->picking--;
        const char *name = _->asset && !result.renderable.isNull() ? _->asset->getName(result.renderable) : nullptr;
        (*callback)(name ? name : "");
        delete callback;
    });
}

bool Scene3DCore::render(double seconds) {
    auto &s = *_;
    // 停了很久再动时从现在算起，不会一下跳到终点
    const double step = std::min(seconds - s.now, 0.05);
    bool moving = false;
    for (auto &[name, turn] : s.turns) {
        if (turn.now == turn.to) continue;
        turn.start += (seconds - s.now) - step;
        const float t = std::min(1.0, (seconds - turn.start) / kTurnSeconds);
        turn.now = t >= 1 ? turn.to : turn.from + (turn.to - turn.from) * (t * t * (3 - 2 * t));
        s.apply(name, turn);
        moving |= turn.now != turn.to;
    }
    s.now = seconds;
    if (s.renderer->beginFrame(s.swapChain)) {
        s.renderer->render(s.view);
        s.renderer->endFrame();
    }
    return moving || s.picking > 0;
}

Scene3DCore::Bytes Scene3DCore::capture() {
    auto &s = *_;
    Bytes pixels(size_t(s.width) * s.height * 4);
    while (!s.renderer->beginFrame(s.swapChain)) s.engine->flushAndWait();
    s.renderer->render(s.view);
    s.renderer->readPixels(0, 0, s.width, s.height, backend::PixelBufferDescriptor(pixels.data(), pixels.size(), backend::PixelDataFormat::RGBA, backend::PixelDataType::UBYTE));
    s.renderer->endFrame();
    s.engine->flushAndWait();
    return pixels;
}
