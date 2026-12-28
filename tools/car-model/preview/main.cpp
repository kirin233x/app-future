// 在电脑上渲染车模出图，用来检查模型，不用装 App。由 render.mjs 编译和调用。
// 用的是 iOS 同一份渲染核心（iosApp/iosApp/Scene3D/Scene3DCore.cpp）。
#include "Scene3DCore.h"

#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <iostream>
#include <iterator>
#include <map>
#include <sstream>

using namespace filament::math;

static Scene3DCore::Bytes read(const std::string &path) {
    std::ifstream in(path, std::ios::binary);
    if (!in) { fprintf(stderr, "打不开 %s\n", path.c_str()); exit(1); }
    return {std::istreambuf_iterator<char>(in), {}};
}

static std::vector<float> numbers(const std::string &text) {
    std::vector<float> out;
    std::stringstream in(text);
    for (std::string part; std::getline(in, part, ',');) out.push_back(std::stof(part));
    return out;
}

/// 从标准输入读命令，一行一条：名字 参数
int main() {
    std::unique_ptr<Scene3DCore> core;
    uint32_t width = 0, height = 0;
    Scene3DCore::Environment env;
    double clock = 0;
    for (std::string line; std::getline(std::cin, line);) {
        std::stringstream in(line);
        std::string name;
        in >> name;
        if (name == "size") {
            in >> width >> height;
            core = std::make_unique<Scene3DCore>(filament::backend::Backend::OPENGL, nullptr, width, height);
        } else if (name == "model") {
            std::string path;
            in >> path;
            if (!core->loadModel(read(path))) { fprintf(stderr, "模型加载失败\n"); return 1; }
        } else if (name == "env") {
            std::string dir, direction, color;
            in >> dir >> env.intensity >> direction >> color >> env.sunIntensity;
            auto d = numbers(direction), c = numbers(color);
            env.ibl = read(dir + "/ibl.ktx");
            env.skybox = read(dir + "/skybox.ktx");
            env.sunDirection = {d[0], d[1], d[2]};
            env.sunColor = {c[0], c[1], c[2]};
            core->setEnvironment(env);
        } else if (name == "background") {
            std::string kind;
            float4 c{0, 0, 0, 1};
            in >> kind >> c.r >> c.g >> c.b;
            core->setBackground(kind == "skybox" ? Scene3DCore::Background::Skybox : kind == "color" ? Scene3DCore::Background::Color : Scene3DCore::Background::Transparent, c);
        } else if (name == "camera") {
            Scene3DCore::Camera c;
            in >> c.yaw >> c.pitch >> c.distance >> c.target.x >> c.target.y >> c.target.z;
            core->setCamera(c);
        } else if (name == "rotate") {
            std::string node;
            float3 axis;
            float degrees;
            in >> node >> axis.x >> axis.y >> axis.z >> degrees;
            if (!core->rotateNode(node, axis, degrees, true)) { fprintf(stderr, "没有节点 %s\n", node.c_str()); return 1; }
        } else if (name == "texture") {
            std::string material, path;
            uint32_t size;
            in >> material >> size >> path;
            if (!core->setTexture(material, size, size, read(path))) { fprintf(stderr, "换贴图失败\n"); return 1; }
        } else if (name == "project") {
            float3 p;
            float2 at{-1, -1};
            in >> p.x >> p.y >> p.z;
            core->project(p, &at);
            printf("project %.0f %.0f\n", at.x, at.y);
        } else if (name == "pick") {
            float x, y;
            in >> x >> y;
            core->pick(x, y, [](std::string node) { printf("pick %s\n", node.c_str()); });
            while (core->render(clock += 0.016)) core->capture();
        } else if (name == "shot") {
            std::string path;
            in >> path;
            while (core->render(clock += 0.05)) {}
            auto pixels = core->capture();
            std::ofstream(path, std::ios::binary).write(reinterpret_cast<char *>(pixels.data()), pixels.size());
        }
    }
}
