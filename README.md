# 拾途 · Shitu Gallery

极简旅行相册：**一个可离线打开的单文件 HTML 页面**，加一个**零依赖的原生 WebView 安卓 App**。  
按「哪次旅行」建相册、选照片、翻看，六种动效展示方式随意切换。

> App 内照片**直接引用手机系统相册原图，不复制一份进 App**：相册数据里只存照片索引，几乎不占空间；删除原图后画廊对应位置会显示「原图已不在相册」。

下载 APK：[Releases](https://github.com/qqq80/shitu-gallery/releases/latest)

## 功能

- **旅行分组**：名称 / 日期 / 地点 / 封面，随时新增、编辑、删除
- **六种展示方式**（详情页底部胶囊切换，窄屏可横向滑动）
  - 叠卡：3D 纵深叠卡（内联 vela-ui `depth-carousel`），拖拽 / 方向键 / 点后排切到前景，点最前面看大图；照片多时只挂当前附近 15 张卡，圆点可横滑、当前点自动居中
  - 弧形：弯曲长廊 + 边缘渐隐（Circular Gallery 风格），点卡片展开；同样只挂视野附近的卡片
  - 扇形：Tilt photo gallery 动效，悬停展开、点击倾斜飞入、带角度飞回原位（含 Canvas 逐像素弯曲）；照片多时只挂前后各 4 张卡
  - 海报：纵向循环海报墙（内联 vela-ui `flying-posters`，WebGL2），海报经过视口时在 3D 里翻飞、边缘渐隐；上下拖拽 / 方向键翻阅，点海报看大图；图集只保留 9 张的环形窗口（随滚动换图），不会把上百张照片拼成一张巨图；无 WebGL2 时降级为图片列表
  - 变形：着色器整屏互融（内联 vela-ui `morph-slider`，WebGL），支持融化 / 涟漪 / 剪切 / 旋涡四种变形，拖拽 / 方向键 / 圆点切换，带色散、漂移与暗角；点照片看大图；只加载当前前后 2 张的纹理（滑出即释放），圆点可横滑；无 WebGL 时降级为图片列表
  - 网格：瀑布流，适合一次看全
- **首页两种排列**：列表顶部「卡片 / 时间流」分段切换（记住选择）；时间流按出发日期倒序、按年份分组，无日期的排在最后，行卡带封面缩略图与照片数徽标，长按/右键菜单同样可用
- **旅行地图（离线示意）**：底栏「地图」页签，内置 Natural Earth 110m 陆地剪影（紧凑编码约 7 KB）与 449 个城市坐标，零外链可离线；标位置以输入为主：编辑旅行时按「地点」文字自动定位，也可输入城市名从下拉点选自动定位；地图拖图钉只作精调（「地图微调」），底图分海洋/经纬网/陆地三层并带投影，标记用封面照片圆片（Polarsteps 风格，无封面回退圆点），按出发日期连虚线航线，悬停/按压放大；地图自动适配所有已标记旅行，点照片圆片直达对应旅行；只画陆地剪影，不画国界与行政区划
- **照片分类（人物 / 风景）**：详情页顶部「全部 / 人物 / 风景」筛选条，系统自带 FaceDetector 离线识别人脸（零依赖、零外链、不联网），结果按照片缓存、只对新增照片补算；筛选联动全部六种展示方式（叠卡/弧形/扇形/海报/变形/网格都只渲染命中照片），网格与灯箱带分类角标，灯箱翻页只在命中照片之间循环；远处小人脸、侧脸、美食宠物等可能归入「风景」，它认的是「有没有人」
- **展示方式自选**：详情页「更多 → 展示方式管理」，勾选想保留的展示方式，底部胶囊只显示选中的（至少保留一种），选择持久保存
- **新增五种展示方式（共 11 种）**：拍立得墙（随机微旋散落、拖动归位、双击大图）、胶片带（按拍摄日期分 Day 分组，原生回传拍摄时间）、相册页（StPageFlip 真实翻页引擎，MIT 零依赖本地内联）、沉浸全屏（整幅照片滑动 + 地点浮层）、瀑布流（两列砖墙保留原比例）；全部支持人物/风景筛选联动
- **新增五种展示方式（共 11 种）**：拍立得墙（随机微旋散落、拖动归位、双击大图）、胶片带（按拍摄日期分 Day 分组，原生回传拍摄时间）、相册页（StPageFlip 真实翻页引擎，MIT 零依赖本地内联）、沉浸全屏（整幅照片滑动 + 地点浮层）、瀑布流（两列砖墙保留原比例）；全部支持人物/风景筛选联动
- **失效照片清理（App 内）**：管理 › 失效照片，一键检查手机相册里已删除的照片并移除失效索引（只删索引不动原图；原生 `existingIds` 分批 IN 查询，查询失败按全部存在处理防误删）
- **长按 / 右键操作菜单**：长按旅行卡或网格照片（桌面右键、键盘 Shift+F10 亦可）弹出 vela-ui `context-menu`，可直接编辑信息、设为封面、删除
- **轻提示**：底部堆叠通知（vela-ui `toast-stack`），最多同时 3 条、带倒计时条、可手动关闭
- **按压反馈**：主按钮 / 幽灵按钮 / 警示按钮带落点水波（vela-ui `ripple-button`，减弱动态时不扩散）
- **管理页**：数据说明翻面卡（`flip-card`）、统计数字滚动（`count-up`）、外观 / 备份与迁移 / 清空数据折叠分组（`accordion-morph`）
- **相册引用模式**（App 内）：调起系统相册多选，照片只记录 `MediaStore` id；原生按宽度档位（240/400/640/960/1280/1600/2560）解码缩放后经 `/photo/{id}?w=N` 路由提供，带内存 LRU 缓存
- **兼容旧数据**：早期版本内嵌的 base64 照片照常显示，可与引用照片混排
- **外观**：浅色 / 深色 / 跟随系统（只换设计令牌），大字号（`html[data-bigfont]`，跟随系统字体缩放，也可在「管理 › 外观」手动开关）
- **备份**：导出 / 导入 JSON；App 内导出保存在 `Android/data/com.xinle.gallery/files/Download/`
- **动效克制**：保留 `prefers-reduced-motion` 回退
- **返回键逐级返回**：页面只暴露 `window.dsBack()`，按 灯箱 → 地图选点器 → 弹层/确认框 → 弧形展开层 → 二级页（回到来源页签）→ 非首页页签 逐级消费，只有一级首页才交系统退出（见 `soft-card-design-system › references/android.md`）
- **界面基准**：`soft-card-design-system` v4（浅灰底 + 白色大圆角卡片 + 单一强调色 + 毛玻璃悬浮底栏），`tokens.css` 与 `soft-card.css` 原样内联进页面，视觉与系统集成用它的令牌与组件（`tokens.css` 是唯一数值来源）
- **动效组件**：内联 [vela-ui](https://github.com/qqq80/vela-ui) v0.5.1 的 9 个组件（`depth-carousel`、`flying-posters`、`morph-slider`、`ripple-button`、`count-up`、`toast-stack`、`context-menu`、`accordion-morph`、`flip-card`）；不引入它的主题与色板，`--v-*` 令牌统一桥接到 `--ui-*`，深色 / 大字随 soft-card 一起切换；组件的触控目标、圆角与按钮外观在「页面适配」段对齐规范
- **品牌**：应用名「拾途」，桌面图标是雾绿浅底上的扇形叠卡（自适应图标，带单色主题图标；源文件在 `android/icon/`）
- **零第三方依赖**：网页无任何外链资源；安卓壳不用 Gradle / AndroidX，只用 `aapt2`、`javac`、`d8`、`zipalign`、`apksigner`

## 目录结构

```
.
├── 旅行画廊.html            # 单文件页面（浏览器直接打开即用）
└── android/                 # 原生 WebView 安卓工程
    ├── build.sh             # 一键出包脚本（Linux / macOS / Git Bash）
    ├── version.env          # 版本号（VERSION_CODE / VERSION_NAME）
    ├── icon/                # 图标源文件（SVG：浅底扇形叠卡）
    └── app/
        ├── AndroidManifest.xml
        ├── assets/
        │   ├── yueji.html   # 与根目录 旅行画廊.html 保持一致
        │   └── boot.js      # 本地镜像双写 / 恢复脚本
        ├── java/com/xinle/gallery/
        │   ├── MainActivity.java   # WebView、选图、/photo 路由、备份导出
        │   ├── MirrorStore.java    # localStorage 镜像与快照
        │   ├── PageInjector.java   # 恢复脚本注入
        │   └── BackupProvider.java # 备份文件 ContentProvider
        └── res/             # 图标（自适应图标 + 各密度 PNG）与字符串
```

## 快速开始

### 网页版

直接用浏览器打开 `旅行画廊.html`：

- 新建旅行 → 添加照片（走文件选择器，压缩后以 base64 存 `localStorage`）
- 适合电脑 / 手机浏览器离线看，也可直接发给别人
- 清浏览器数据会丢，记得在「管理」页导出 JSON

### 安卓 App

1. 到 [Releases](https://github.com/qqq80/shitu-gallery/releases/latest) 下载 `shitu-gallery-v*.apk`
2. 手机允许「安装未知来源应用」后安装（Android 8.0+）
3. 首次「添加照片」会请求相册读取权限，选择允许访问全部照片
4. 之后照片都从系统相册读取，App 内只存索引

## 自动出包（GitHub Actions）

推一个 `v*` tag 就自动构建 APK 并发布 Release：

```bash
git tag v1.2.0 && git push origin v1.2.0
```

- 工作流 `.github/workflows/android.yml`：tag 触发；也可在 Actions 页手动 Run workflow，只出构建产物不发 Release
- tag 必须与 `android/version.env` 的 `VERSION_NAME` 一致，否则工作流直接失败
- 签名密钥通过仓库 Secrets 提供，和本地出包是同一把 key（否则老版本无法覆盖升级）：
  - `KEYSTORE_BASE64`：`base64 -w0 android/keystore/xinlecare.jks`（Windows 可用 `python -c "import base64,sys;print(base64.b64encode(open(sys.argv[1],'rb').read()).decode())" android/keystore/xinlecare.jks`）
  - `KEYSTORE_PASSWORD`：`android/keystore/keystore.properties` 里的 `storePassword`
- Secret 缺失时工作流直接报错退出，不会临时生成新密钥

## 自行构建 APK

环境：

- JDK 17+（`javac` / `keytool`）
- Android SDK：`platforms/android-34`、`build-tools/34.0.0`（需要 `aapt2`、`aapt`、`zipalign`、`apksigner`）
- Python 3（打包 `classes.dex` 用）
- **D8**：build-tools 34 自带的 D8 较旧，若用新 JDK 编译出现报错，可换用 build-tools 35 的 `d8.jar` 并设置 `D8_JAR` 环境变量

```bash
export ANDROID_SDK_ROOT=/path/to/android-sdk
# 可选：export D8_JAR=/path/to/build-tools/35.0.0/lib/d8.jar
cd android
./build.sh
```

产物为 `android/shitu-gallery-v<版本号>.apk`（脚本输出文件名见 `build.sh`）。

说明：

- 仓库**不包含签名密钥**。首次构建时 `build.sh` 会在 `android/keystore/` 下自动生成新密钥；之后请自行备份并长期复用，否则新包无法覆盖旧包升级。
- Windows 下原生 `aapt2.exe` 对含中文的工程路径不友好，请将工程放到纯 ASCII 路径再构建；`aapt dump badging` 对中文 APK 文件名也会报错，核验时可复制一份 ASCII 文件名。
- 升级版本：修改 `android/version.env` 中的 `VERSION_CODE`（递增）与 `VERSION_NAME`。

## 数据与隐私

- 全部数据只存在本机，不联网、不上传
- 网页版：`localStorage['gallery.v1']`（外观偏好另存 `gallery.theme` / `gallery.bigfont`）
- App 版：WebView `localStorage` + 原生镜像 `filesDir/gallery/mirror.json`（含 3 份快照，异常时自动恢复）
- **外观同步（App 内）**：系统深色 / 字体缩放由壳写进 `<html>` 的 `data-theme` / `data-bigfont`，页面首屏直接出对应令牌；用户在「管理 › 外观」手动选择后，页面通过 `YuejiBridge.setTheme()` 让壳同步状态栏图标与窗口底色。壳不使用 `setForceDark`，`textZoom` 固定 100
- **引用模式**：相册只记录照片的 `MediaStore` id 和宽高，照片本体不写入 App。卸载 App 不会删除相册原图；反过来，在系统相册删除原图后，画廊里对应照片会显示占位
- 备份 JSON 保存的是旅行信息与照片索引：**换手机后照片索引不会自动对应**，需要迁移照片本体时请另行导出原图
- 权限：仅「读取相册照片」（Android 13+ 为 `READ_MEDIA_IMAGES`，Android 12 及以下为 `READ_EXTERNAL_STORAGE`）

## 致谢

- 扇形展示的动效参数与实现源自 [transitions.dev](https://transitions.dev) Community 的「Tilt photo gallery」配方
- 叠卡 / 弧形展示的思路参考 [React Bits](https://www.reactbits.dev) 的 Depth Carousel 与 Circular Gallery
- 叠卡轮播、飞行海报、变形滑块、水波按钮、数字滚动、堆叠通知、操作菜单、折叠面板、翻面卡内联自 [vela-ui](https://github.com/qqq80/vela-ui) v0.5.1（MIT）

## License

[MIT](LICENSE)
