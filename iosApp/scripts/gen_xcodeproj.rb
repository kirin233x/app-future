# 重新生成 iosApp.xcodeproj（新增 / 删除 .m / .swift 文件后运行，避免手改 pbxproj）
#   gem install xcodeproj && ruby iosApp/scripts/gen_xcodeproj.rb && (cd iosApp && pod install)
# 两个 target：iosApp（App）和 CarWidget（桌面小组件，只有 iosApp/CarWidget 下的 Swift，不依赖任何 pod）。
# 规则：iosApp/iosApp 下所有 .m / .mm / .cpp / .swift 进编译，.h / .plist 作为引用，Assets.xcassets 和仓库根目录的 assets/scene3d、assets/lottie、assets/carsale 进资源；子目录（如 Modules/）自动建组。
require 'xcodeproj'

root = File.expand_path('..', __dir__)
src_dir = File.join(root, 'iosApp')
path = File.join(root, 'iosApp.xcodeproj')
FileUtils.rm_rf(path)

proj = Xcodeproj::Project.new(path)
target = proj.new_target(:application, 'iosApp', :ios, '16.0', nil, :objc)
main_group = proj.main_group.new_group('iosApp', 'iosApp')

groups = { '.' => main_group }
sources = []
Dir.chdir(src_dir) do
  Dir.glob('**/*').sort.each do |f|
    if f == 'Assets.xcassets' # 图标、启动图（tools/app-icon/generate.js 生成）
      target.add_resources([main_group.new_reference(f)])
      next
    end
    next if File.directory?(f) || f.start_with?('Assets.xcassets/')
    next unless %w[.m .mm .cpp .h .plist .swift].include?(File.extname(f))
    next if File.basename(f) == 'AppConfig.plist' # 本地配置，不入工程（由 Run Script 拷贝）
    dir = File.dirname(f)
    group = groups[dir] ||= dir.split('/').inject(main_group) { |g, d| g[d] || g.new_group(d, d) }
    ref = group.new_reference(File.basename(f))
    ref.last_known_file_type = 'sourcecode.cpp.objcpp' if f.end_with?('.mm') # xcodeproj 不认识这个后缀，不写就不会编译
    sources << ref if %w[.m .mm .cpp .swift].include?(File.extname(f))
  end
end
target.add_file_references(sources)
# 三端共用的车模、场景、Lottie 动画和选车示例图，整个目录原样放进 App 包，路径是 scene3d/...、lottie/...、carsale/...
%w[scene3d lottie carsale].each do |dir|
  ref = proj.main_group.new_reference("../assets/#{dir}")
  ref.last_known_file_type = 'folder'
  target.add_resources([ref])
end

target.build_configurations.each do |c|
  s = c.build_settings
  s['INFOPLIST_FILE'] = 'iosApp/Info.plist'
  s['PRODUCT_BUNDLE_IDENTIFIER'] = 'com.carai.app'
  s['PRODUCT_NAME'] = '$(TARGET_NAME)'
  s['IPHONEOS_DEPLOYMENT_TARGET'] = '16.0'
  s['TARGETED_DEVICE_FAMILY'] = '1,2' # iPhone + iPad
  s['CODE_SIGN_STYLE'] = 'Automatic'
  s['ENABLE_USER_SCRIPT_SANDBOXING'] = 'NO'
  s['CLANG_ENABLE_OBJC_ARC'] = 'YES'
  s['ENABLE_BITCODE'] = 'NO'
  s['OTHER_LDFLAGS'] = ['$(inherited)', '-ObjC']
  # ObjC + Swift 混编：Swift 写在 iosApp/Modules/Swift，ObjC 通过生成的 iosApp-Swift.h 调用
  s['SWIFT_VERSION'] = '5.0'
  s['CLANG_ENABLE_MODULES'] = 'YES'
  s['CLANG_CXX_LANGUAGE_STANDARD'] = 'gnu++20' # Filament 的头文件要求 c++20；gnu 是因为代码里用了 typeof
  s['SWIFT_OBJC_INTERFACE_HEADER_NAME'] = 'iosApp-Swift.h'
  s['LD_RUNPATH_SEARCH_PATHS'] = ['$(inherited)', '@executable_path/Frameworks']
  s['ASSETCATALOG_COMPILER_APPICON_NAME'] = 'AppIcon'
  s['CODE_SIGN_ENTITLEMENTS'] = 'iosApp/iosApp.entitlements'
end

# 桌面小组件
widget = proj.new_target(:app_extension, 'CarWidget', :ios, '16.0', nil, :swift)
widget_group = proj.main_group.new_group('CarWidget', 'CarWidget')
Dir.glob(File.join(root, 'CarWidget', '*')).sort.each do |f|
  ref = widget_group.new_reference(File.basename(f))
  widget.add_file_references([ref]) if f.end_with?('.swift')
end
widget.build_configurations.each do |c|
  s = c.build_settings
  s['INFOPLIST_FILE'] = 'CarWidget/Info.plist'
  s['PRODUCT_BUNDLE_IDENTIFIER'] = 'com.carai.app.widget' # 必须以 App 的 id 开头
  s['PRODUCT_NAME'] = '$(TARGET_NAME)'
  s['IPHONEOS_DEPLOYMENT_TARGET'] = '16.0'
  s['TARGETED_DEVICE_FAMILY'] = '1,2'
  s['CODE_SIGN_STYLE'] = 'Automatic'
  s['CODE_SIGN_ENTITLEMENTS'] = 'CarWidget/CarWidget.entitlements'
  s['SWIFT_VERSION'] = '5.0'
  s['APPLICATION_EXTENSION_API_ONLY'] = 'YES'
  s['SKIP_INSTALL'] = 'YES'
  s['LD_RUNPATH_SEARCH_PATHS'] = ['$(inherited)', '@executable_path/Frameworks', '@executable_path/../../Frameworks']
end
target.add_dependency(widget)
# 要排在下面的脚本之前，否则 Xcode 会报「Cycle inside iosApp」
embed = target.new_copy_files_build_phase('Embed App Extensions')
embed.symbol_dst_subfolder_spec = :plug_ins
embed.add_file_reference(widget.product_reference).settings = { 'ATTRIBUTES' => ['RemoveHeadersOnCopy'] }

phase = target.new_shell_script_build_phase('Copy AppConfig.plist (optional)')
phase.shell_script = <<~SH
  # 若 iosApp/AppConfig.plist 存在（本地文件，不入库），拷进 App 包；否则接口走 Mock、AI 助手仅离线模式
  SRC="${SRCROOT}/iosApp/AppConfig.plist"
  DST="${TARGET_BUILD_DIR}/${UNLOCALIZED_RESOURCES_FOLDER_PATH}/AppConfig.plist"
  if [ -f "$SRC" ]; then cp "$SRC" "$DST"; echo "copied AppConfig.plist"; else rm -f "$DST"; echo "no AppConfig.plist"; fi
SH
phase.always_out_of_date = '1' if phase.respond_to?(:always_out_of_date=)
proj.save

scheme = Xcodeproj::XCScheme.new
scheme.configure_with_targets(target, nil, launch_target: true)
scheme.save_as(path, 'iosApp', true)
puts "generated #{path}"
