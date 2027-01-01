-- ============================================
-- 中文Android快速开发工具库 (优化版 v2.0)
-- 运行环境: AndLua / LuaJava
-- ============================================

-- ========== 基础工具函数 ==========

--- 字符串截取（取两字符串之间的内容）
function 截取(str, str1, str2)
    str1 = str1:gsub("%p", function(s) return "%" .. s end)
    return (str:match(str1 .. "(.-)" .. str2))
end

--- 字符串替换（自动转义特殊字符）
function 替换(str, str1, str2)
    str1 = str1:gsub("%p", function(s) return "%" .. s end)
    str2 = str2:gsub("%%", "%%%%")
    return (str:gsub(str1, str2))
end

--- 获取字符串长度（UTF-8安全）
function 字符串长度(str)
    return utf8.len(str) or #str
end

--- 按UTF-8索引截取子串
function sjj(s, i, j)
    i, j = tonumber(i), tonumber(j)
    i = utf8.offset(s, i)
    j = ((j or -1) == -1 and -1) or utf8.offset(s, j + 1) - 1
    return string.sub(s, i, j)
end

--- 取小数点后n位（四舍五入）
function 取小数点后n位(d, n)
    import "java.math.BigDecimal"
    local b = BigDecimal(tostring(d))
    return b.setScale(n, BigDecimal.ROUND_HALF_UP).doubleValue()
end

--- 生成随机整数
function 随机数(a, b)
    return math.random(a, b)
end

--- 执行Lua代码字符串
function 执行代码(代码)
    local ok, err = pcall(loadstring(代码))
    if not ok then
        print("执行代码失败: " .. tostring(err))
    end
    return ok
end

--- 执行Shell命令并返回输出
function shell脚本(cmd)
    local p = io.popen(tostring(cmd))
    if not p then return nil end
    local s = p:read("*a")
    p:close()
    return s
end

--- 打印内容到控制台
function 打印(a)
    print(a)
end

-- ========== 单位转换 ==========

function dp2px(dpValue)
    local scale = activity.getResources().getDisplayMetrics().scaledDensity
    return dpValue * scale + 0.5
end

function px2dp(pxValue)
    local scale = activity.getResources().getDisplayMetrics().scaledDensity
    return pxValue / scale + 0.5
end

function px2sp(pxValue)
    local scale = activity.getResources().getDisplayMetrics().scaledDensity
    return pxValue / scale + 0.5
end

function sp2px(spValue)
    local scale = activity.getResources().getDisplayMetrics().scaledDensity
    return spValue * scale + 0.5
end

-- ========== 颜色处理 ==========

--- 颜色字符串转16进制整数
function 转16进制(a)
    if not a or a == "" then return 0 end
    a = a:match("#(.+)") or a
    if #a == 6 then
        return tonumber("0xff" .. a) or 0
    elseif #a == 8 then
        return tonumber("0x" .. a) or 0
    else
        return tonumber(a) or 0
    end
end

--- 创建带颜色的SpannableString
function 颜色字体(t, c)
    import "android.text.SpannableString"
    import "android.text.style.ForegroundColorSpan"
    import "android.text.Spanned"
    local sp = SpannableString(t)
    sp.setSpan(ForegroundColorSpan(c), 0, #sp, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
    return sp
end

-- ========== Activity/窗口操作 ==========

--- 设置Activity标题
function 窗口标题(a)
    activity.setTitle(a)
end

--- 载入布局页面
function 载入页面(a)
    activity.setContentView(loadlayout(a))
end

--- 隐藏ActionBar标题栏
function 隐藏标题栏()
    local bar = activity.getSupportActionBar()
    if bar then bar.hide() end
end

--- 设置主题
function 设置主题(a)
    activity.setTheme(a)
end

--- 设置全屏模式
function 窗口全屏()
    activity.getWindow().setFlags(
        WindowManager.LayoutParams.FLAG_FULLSCREEN,
        WindowManager.LayoutParams.FLAG_FULLSCREEN
    )
end

--- 取消全屏模式
function 取消全屏()
    activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
end

--- 完整全屏（含刘海屏适配）
function 全屏()
    local window = activity.getWindow()
    window.getDecorView().setSystemUiVisibility(
        View.SYSTEM_UI_FLAG_FULLSCREEN |
        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
    )
    window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
    xpcall(function()
        local lp = window.getAttributes()
        lp.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        window.setAttributes(lp)
    end, function() end)
end

--- 设置状态栏颜色（API 21+）
function 状态栏颜色(a)
    if Build.VERSION.SDK_INT >= 21 then
        activity.getWindow().addFlags(
            WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
        )
        activity.getWindow().setStatusBarColor(a)
    end
end

--- 沉浸状态栏（API 19+）
function 沉浸状态栏()
    if Build.VERSION.SDK_INT >= 19 then
        activity.getWindow().addFlags(
            WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
        )
    end
end

--- 亮色状态栏文字（API 23+）
function 状态栏亮色()
    if Build.VERSION.SDK_INT >= 23 then
        activity.getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        )
    end
end

--- 禁止截屏
function 禁止截图()
    activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE)
end

--- 设置屏幕方向
function 横屏模式()
    activity.setRequestedOrientation(0)
end

function 竖屏模式()
    activity.setRequestedOrientation(1)
end

function 自动旋转()
    activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR)
end

--- Activity切换淡入动画
function 淡入动画()
    activity.overridePendingTransition(
        android.R.anim.fade_in,
        android.R.anim.fade_out
    )
end

--- 返回桌面（后台运行）
function 返回桌面()
    activity.moveTaskToBack(true)
end
后台运行 = 返回桌面

--- 跳转到新Activity
function 跳转页面(a)
    activity.newActivity(a)
end

--- 关闭当前Activity
function 关闭页面()
    activity.finish()
end
结束程序 = 关闭页面

--- 重建Activity
function 重构页面()
    activity.recreate()
end

-- ========== 控件操作 ==========

--- 设置TextView文本
function 设置文本(a, b)
    if a and a.setText then a.setText(b) end
end

--- 获取TextView文本
function 获取文本(a)
    if a and a.Text then return a.Text() end
    return ""
end

--- 设置控件可见性
function 显示(id)
    if id then id.setVisibility(0) end
end

function 隐藏(id)
    if id then id.setVisibility(8) end
end

--- 从父布局移除子控件
function 删除控件(父布局, 子控件)
    if 父布局 and 子控件 then
        return 父布局.removeView(子控件)
    end
    return false
end

--- 设置控件背景颜色
function 控件颜色(id, cc)
    if id then id.setBackgroundColor(cc) end
end

--- 设置控件圆角背景
function 控件圆角(view, insideColor, radius)
    import "android.graphics.drawable.GradientDrawable"
    local drawable = GradientDrawable()
    drawable.setShape(GradientDrawable.RECTANGLE)
    drawable.setColor(insideColor)
    drawable.setCornerRadii({
        radius, radius, radius, radius,
        radius, radius, radius, radius
    })
    view.setBackgroundDrawable(drawable)
end

--- 设置控件边框+圆角
function 控件边框(id, radius, fillColor, strokeColor)
    import "android.graphics.Color"
    import "android.graphics.drawable.GradientDrawable"
    local drawable = GradientDrawable()
    drawable.setShape(GradientDrawable.RECTANGLE)
    drawable.setColor(Color.parseColor(fillColor))
    drawable.setCornerRadii({
        radius, radius, radius, radius,
        radius, radius, radius, radius
    })
    drawable.setStroke(2, Color.parseColor(strokeColor))
    id.setBackgroundDrawable(drawable)
end

--- 设置控件旋转角度
function 设置旋转度(数值, id)
    if id then id.setRotation(数值) end
end

--- 按钮着色
function 按钮颜色(aa, id)
    import "android.graphics.PorterDuffColorFilter"
    import "android.graphics.PorterDuff"
    if aa and aa.getBackground then
        aa.getBackground().setColorFilter(
            PorterDuffColorFilter(id, PorterDuff.Mode.SRC_ATOP)
        )
    end
end

--- 编辑框着色
function 编辑框颜色(id, cc)
    import "android.graphics.PorterDuffColorFilter"
    import "android.graphics.PorterDuff"
    if id and id.getBackground then
        id.getBackground().setColorFilter(
            PorterDuffColorFilter(cc, PorterDuff.Mode.SRC_ATOP)
        )
    end
end

--- 进度条着色
function 进度条颜色(id, cc)
    import "android.graphics.PorterDuffColorFilter"
    import "android.graphics.PorterDuff"
    if id and id.IndeterminateDrawable then
        id.IndeterminateDrawable.setColorFilter(
            PorterDuffColorFilter(cc, PorterDuff.Mode.SRC_ATOP)
        )
    end
end

--- 获取控件背景颜色
function 获取控件颜色(id)
    import "android.graphics.drawable.ColorDrawable"
    if id and id.getBackground then
        local bg = id.getBackground()
        if bg and bg.mutate then
            bg = bg.mutate()
            if bg.getColor then
                return 4294967296 + bg.getColor()
            end
        end
    end
    return 0
end

-- ========== 字体样式 ==========

--- 加载自定义字体
function 字体(路径)
    import "java.io.File"
    import "android.graphics.Typeface"
    return Typeface.createFromFile(
        File(activity.getLuaDir() .. "/res/" .. 路径)
    )
end

--- 设置中划线
function 设置中划线(a)
    if a and a.getPaint then
        a.getPaint().setFlags(Paint.STRIKE_THRU_TEXT_FLAG)
    end
end

--- 设置下划线
function 设置下划线(a)
    if a and a.getPaint then
        a.getPaint().setFlags(Paint.UNDERLINE_TEXT_FLAG)
    end
end

--- 设置字体加粗
function 设置字体加粗(a)
    if a and a.getPaint then
        a.getPaint().setFakeBoldText(true)
    end
end

--- 设置斜体
function 设置斜体(a)
    if a and a.getPaint then
        a.getPaint().setTextSkewX(0.2)
    end
end

-- ========== 动画效果 ==========

--- 文字颜色闪烁动画
function 闪动字体(控件, 频率, 颜色1, 颜色2, 颜色3, 颜色4)
    import "android.animation.ObjectAnimator"
    import "android.animation.ArgbEvaluator"
    import "android.animation.ValueAnimator"
    local colorAnim = ObjectAnimator.ofInt(
        控件, "textColor",
        {颜色1, 颜色2, 颜色3, 颜色4}
    )
    colorAnim.setDuration(频率)
    colorAnim.setEvaluator(ArgbEvaluator())
    colorAnim.setRepeatCount(ValueAnimator.INFINITE)
    colorAnim.setRepeatMode(ValueAnimator.REVERSE)
    colorAnim.start()
end

--- 控件背景渐变动画
function 控件背景渐变动画(view, color1, color2, color3, color4)
    import "android.animation.ObjectAnimator"
    import "android.animation.ArgbEvaluator"
    import "android.animation.ValueAnimator"
    local colorAnim = ObjectAnimator.ofInt(
        view, "backgroundColor",
        {color1, color2, color3, color4}
    )
    colorAnim.setDuration(3000)
    colorAnim.setEvaluator(ArgbEvaluator())
    colorAnim.setRepeatCount(ValueAnimator.INFINITE)
    colorAnim.setRepeatMode(ValueAnimator.REVERSE)
    colorAnim.start()
end

--- 水珠弹性动画
function 水珠动画(控件, time)
    import "android.animation.ObjectAnimator"
    ObjectAnimator.ofFloat(控件, "scaleX", {1, 0.8, 1.3, 0.9, 1})
        .setDuration(time).start()
    ObjectAnimator.ofFloat(控件, "scaleY", {1, 0.8, 1.3, 0.9, 1})
        .setDuration(time).start()
end

--- 控件列表入场动画
function 控件载入动画(id)
    import "android.view.animation.AnimationSet"
    import "android.view.animation.LayoutAnimationController"
    import "android.view.animation.AlphaAnimation"
    import "android.view.animation.TranslateAnimation"
    import "android.view.animation.Animation"
    local animationSet = AnimationSet(true)
    local controller = LayoutAnimationController(animationSet, 0.3)
    controller.setOrder(LayoutAnimationController.ORDER_NORMAL)
    id.setLayoutAnimation(controller)

    local alpha = AlphaAnimation(0, 1)
    alpha.setDuration(600)
    animationSet.addAnimation(alpha)

    local translate = TranslateAnimation(
        Animation.RELATIVE_TO_PARENT, 1,
        Animation.RELATIVE_TO_SELF, 0,
        Animation.RELATIVE_TO_SELF, 0,
        Animation.RELATIVE_TO_SELF, 0
    )
    translate.setDuration(1000)
    animationSet.addAnimation(translate)
end

-- ========== 图片处理 ==========

--- 色调调整（色相/饱和度/亮度）
function 色调(路径, 度, 值, 亮)
    import "android.graphics.ColorMatrix"
    import "android.graphics.ColorMatrixColorFilter"
    import "android.graphics.Bitmap"
    import "android.graphics.Canvas"
    import "android.graphics.Paint"
    local 运算值 = 50
    local 饱和度 = ColorMatrix()
    local 色相 = ColorMatrix()
    local 亮度 = ColorMatrix()
    local atrix = ColorMatrix()

    饱和度.reset()
    饱和度.setSaturation(度 * 1 / 运算值)

    local mHueValue = (值 - 运算值) * 1 / 运算值 * 180
    色相.reset()
    色相.setRotate(0, mHueValue)
    色相.setRotate(1, mHueValue)
    色相.setRotate(2, mHueValue)

    local mLigh = 亮 * 1 / 运算值
    亮度.reset()
    亮度.setScale(mLigh, mLigh, mLigh, 1)

    atrix.reset()
    atrix.postConcat(饱和度)
    atrix.postConcat(色相)
    atrix.postConcat(亮度)

    local bmp = Bitmap.createBitmap(
        路径.getWidth(), 路径.getHeight(),
        Bitmap.Config.ARGB_8888
    )
    local c = Canvas(bmp)
    local p = Paint()
    p.setAntiAlias(true)
    p.setColorFilter(ColorMatrixColorFilter(atrix))
    c.drawBitmap(路径, 0, 0, p)
    return bmp
end

--- 设置图片透明度
function 透明度(bitmap, alpha)
    import "android.graphics.Canvas"
    import "android.graphics.Rect"
    import "android.graphics.Paint"
    import "android.graphics.RectF"
    import "android.graphics.PorterDuff"
    import "android.graphics.PorterDuffXfermode"
    import "android.graphics.Bitmap"
    local output = Bitmap.createBitmap(
        bitmap.getWidth(), bitmap.getHeight(),
        Bitmap.Config.ARGB_8888
    )
    local canvas = Canvas(output)
    local paint = Paint()
    paint.setAlpha(alpha)
    local rect = Rect(0, 0, bitmap.getWidth(), bitmap.getHeight())
    local rectF = RectF(rect)
    paint.setAntiAlias(true)
    canvas.drawARGB(0, 0, 0, 0)
    canvas.drawRect(rectF, paint)
    paint.setXfermode(PorterDuffXfermode(PorterDuff.Mode.SRC_IN))
    canvas.drawBitmap(bitmap, rect, rect, paint)
    return output
end

--- 圆形裁剪图片
function 圆形图片(bitmap)
    import "android.graphics.PorterDuffXfermode"
    import "android.graphics.Paint"
    import "android.graphics.RectF"
    import "android.graphics.Bitmap"
    import "android.graphics.PorterDuff"
    import "android.graphics.Rect"
    import "android.graphics.Canvas"
    local width = bitmap.getWidth()
    local output = Bitmap.createBitmap(
        width, bitmap.getHeight(),
        Bitmap.Config.ARGB_8888
    )
    local canvas = Canvas(output)
    local paint = Paint()
    local rect = Rect(0, 0, bitmap.getWidth(), bitmap.getHeight())
    local rectF = RectF(rect)
    paint.setAntiAlias(true)
    canvas.drawARGB(0, 0, 0, 0)
    paint.setColor(0xff424242)
    canvas.drawRoundRect(rectF, width / 2, bitmap.getHeight() / 2, paint)
    paint.setXfermode(PorterDuffXfermode(PorterDuff.Mode.SRC_IN))
    canvas.drawBitmap(bitmap, rect, rect, paint)
    return output
end

--- ImageView设置图片
function 设置图片(id, icon)
    if id and id.setImageBitmap then
        id.setImageBitmap(loadbitmap(icon))
    end
end

--- 从ImageView获取Bitmap
function 获取ImageView的图片(id)
    if id then
        id.setDrawingCacheEnabled(true)
        return id.getDrawingCache()
    end
    return nil
end

--- 保存Bitmap到文件
function 保存图片(name, bm)
    import "java.io.File"
    import "java.io.FileOutputStream"
    import "android.graphics.Bitmap"
    if not bm then return false end
    name = tostring(name)
    local f = File(name)
    local out = FileOutputStream(f)
    bm.compress(Bitmap.CompressFormat.PNG, 90, out)
    out.flush()
    out.close()
    return true
end

--- 加载GIF图片作为背景
function 加载gif图片(id, file)
    id.background = LuaBitmapDrawable(file)
end

-- ========== 文件操作 ==========

--- 创建文件
function 创建文件(a)
    import "java.io.File"
    return File(a).createNewFile()
end

--- 创建单级文件夹
function 创建文件夹(a)
    import "java.io.File"
    return File(a).mkdir()
end

--- 创建多级文件夹
function 创建多级文件夹(a)
    import "java.io.File"
    return File(a).mkdirs()
end

--- 移动/重命名文件
function 移动文件(a, b)
    import "java.io.File"
    return File(a).renameTo(File(b))
end

--- 写入文件（自动创建父目录）
function 写入文件(路径, 内容)
    import "java.io.File"
    local file = File(路径)
    if not file.exists() then
        local parent = file.getParentFile()
        if parent and not parent.isDirectory() then
            parent.mkdirs()
        end
    end
    local f = io.open(路径, "w+")
    if f then
        f:write(内容)
        f:close()
        return true
    end
    return false
end

--- 读取文件全部内容
function 读取文件(路径)
    local f = io.open(路径, "r")
    if not f then return nil end
    local content = f:read("*a")
    f:close()
    return content
end

--- 删除文件
function 删除文件(路径)
    return os.remove(路径)
end

--- 判断文件是否存在
function 文件是否存在(id)
    import "java.io.File"
    return File(id).exists()
end

--- 获取文件最后修改时间
function 文件修改时间(path)
    import "java.io.File"
    return File(path).lastModified()
end

--- 获取文件名（从路径提取）
function 取文件名(path)
    return path:match(".+/(.+)$") or path
end

--- 获取文件的父文件夹
function 获取文件的父文件夹(路径)
    import "java.io.File"
    return File(路径).getParentFile()
end

--- 获取Lua脚本执行目录
function 获取Lua文件的执行路径()
    return activity.getLuaDir()
end

--- 替换文件中的字符串
function 替换文件字符串(路径, 要替换的字符串, 替换成的字符串)
    if not 路径 then return false end
    路径 = tostring(路径)
    local f = io.open(路径, "r")
    if not f then return false end
    local 内容 = f:read("*a")
    f:close()
    if not 内容 then return false end
    f = io.open(路径, "w+")
    if not f then return false end
    f:write(内容:gsub(要替换的字符串, 替换成的字符串))
    f:close()
    return true
end

--- 解压ZIP文件
function 解压zip(ZIP路径, 解压到的路径)
    ZipUtil.unzip(ZIP路径, 解压到的路径)
end

--- 读取ZIP包内文件内容
function 读取zip包内文件的内容(zipfile, file, code)
    import "java.util.zip.ZipFile"
    import "java.io.BufferedReader"
    import "java.io.InputStreamReader"
    local zf = ZipFile(File(tostring(zipfile)))
    local entries = zf.entries()
    local str = {}
    code = code or "utf-8"
    while entries.hasMoreElements() do
        local entry = entries.nextElement()
        if tostring(entry) == tostring(file) then
            local br = BufferedReader(
                InputStreamReader(zf.getInputStream(entry), code)
            )
            local line = br.readLine()
            while line ~= nil do
                str[#str + 1] = line
                line = br.readLine()
            end
            break
        end
    end
    zf.close()
    return table.concat(str, "\n")
end

-- ========== 屏幕/设备信息 ==========

--- 获取屏幕宽度（像素）
function 获取屏幕宽()
    return activity.getWidth()
end

--- 获取屏幕高度（像素）
function 获取屏幕高()
    return activity.getHeight()
end

--- 获取屏幕尺寸（英寸）
function 获取屏幕尺寸(ctx)
    import "android.util.DisplayMetrics"
    local dm = DisplayMetrics()
    ctx.getWindowManager().getDefaultDisplay().getMetrics(dm)
    local diagonal = math.sqrt(
        dm.widthPixels ^ 2 + dm.heightPixels ^ 2
    )
    return diagonal / (160 * dm.density)
end

--- 获取外部存储根路径
function 获取手机存储路径()
    return Environment.getExternalStorageDirectory().toString()
end

--- 获取设备Android ID
function 获取设备标识码()
    import "android.provider.Settings$Secure"
    return Secure.getString(
        activity.getContentResolver(),
        Secure.ANDROID_ID
    )
end

--- 获取IMEI（Android 10+可能返回null）
function 获取IMEI()
    import "android.content.Context"
    import "android.telephony.TelephonyManager"
    local tm = activity.getSystemService(Context.TELEPHONY_SERVICE)
    if tm then
        return tm.getDeviceId()
    end
    return nil
end

--- 获取系统壁纸
function 获取壁纸()
    import "android.app.WallpaperManager"
    local wm = WallpaperManager.getInstance(activity)
    return wm.getDrawable()
end

--- 打印详细设备信息
function 打印出设备信息()
    import "android.provider.Settings$Secure"
    local info = {
        "手机型号：" .. Build.MODEL,
        "安卓版本：" .. Build.VERSION.RELEASE,
        "产品型号：" .. Build.PRODUCT,
        "版本显示：" .. Build.DISPLAY,
        "系统定制商：" .. Build.BRAND,
        "设备参数：" .. Build.DEVICE,
        "开发代号：" .. Build.VERSION.CODENAME,
        "SDK版本号：" .. Build.VERSION.SDK,
        "CPU类型：" .. Build.CPU_ABI,
        "硬件类型：" .. Build.HARDWARE,
        "主机地址：" .. Build.HOST,
        "生产ID：" .. Build.ID,
        "ROM制造商：" .. Build.MANUFACTURER,
        "安卓ID：" .. Secure.getString(
            activity.getContentResolver(),
            Secure.ANDROID_ID
        ),
    }
    -- 获取应用版本
    xpcall(function()
        local pi = activity.getPackageManager()
            .getPackageInfo(activity.getPackageName(), 0)
        info[#info + 1] = "当前app版本名：" .. tostring(pi.versionName)
        info[#info + 1] = "当前app版本号：" .. tostring(pi.versionCode)
    end, function() end)

    print(table.concat(info, "\n"))
end

-- ========== 对话框/提示 ==========

--- 短提示Toast
function 提示(a)
    Toast.makeText(activity, tostring(a), Toast.LENGTH_SHORT).show()
end

--- Material Design风格Toast
function MD提示(str, bgColor, textColor, elevation, radius)
    import "android.widget.Toast"
    import "android.widget.TextView"
    import "android.widget.CardView"
    local toast = Toast.makeText(activity, "", Toast.LENGTH_SHORT)
    local layout = {
        CardView,
        CardElevation = elevation or 4,
        radius = radius or 8,
        background = bgColor or 0xff333333,
        {
            TextView,
            id = "mess",
            layout_margin = "7dp",
            textSize = "13sp",
            TextColor = textColor or 0xffffffff,
            layout_gravity = "center",
            text = tostring(str),
        }
    }
    toast.setView(loadlayout(layout))
    toast.show()
end

--- 简单确认对话框
function 弹窗1(title, message, btnText, callback)
    import "android.app.AlertDialog"
    AlertDialog.Builder(activity)
        .setTitle(title)
        .setMessage(message)
        .setPositiveButton(btnText, {
            onClick = function()
                if callback then callback() end
            end
        })
        .show()
end

-- ========== SnackerBar（底部提示条）==========

import "android.animation.Animator"
import "android.animation.ValueAnimator"
import "android.view.animation.AccelerateDecelerateInterpolator"

SnackerBar = { shouldDismiss = true }
local w = activity.width

local layout = {
    LinearLayout,
    Gravity = "bottom",
    {
        LinearLayout,
        layout_height = -2,
        layout_width = -1,
        Gravity = "center",
        BackgroundColor = 0xff333333,
        {
            TextView,
            textColor = 0xffffffff,
            layout_weight = 0.8,
            paddingLeft = "10dp",
            paddingTop = "5dp",
            paddingBottom = "5dp",
            layout_width = 0,
        },
        {
            Button,
            layout_height = -2,
            style = "?android:attr/buttonBarButtonStyle",
            text = "DONE",
        }
    }
}

local function addView(view)
    local params = ViewGroup.LayoutParams(-1, -1)
    activity.Window.DecorView.addView(view, params)
end

local function removeView(view)
    activity.Window.DecorView.removeView(view)
end

function SnackerBar:msg(textMsg)
    self.textView.text = textMsg
    return self
end

function SnackerBar:actionText(textAction)
    self.actionView.text = textAction
    return self
end

function SnackerBar:action(func)
    self.actionView.onClick = function()
        if func then func() end
        self:dismiss()
    end
    return self
end

function SnackerBar:show()
    local view = self.view
    addView(view)
    view.translationY = 300
    view.animate()
        .translationY(0)
        .setInterpolator(AccelerateDecelerateInterpolator())
        .setDuration(400)
        .start()
    indefiniteDismiss(self)
end

function indefiniteDismiss(snackerBar)
    task(2000, function()
        if snackerBar.shouldDismiss == true then
            snackerBar:dismiss()
        else
            indefiniteDismiss(snackerBar)
        end
    end)
end

function SnackerBar:dismiss()
    local view = self.view
    view.animate()
        .translationY(300)
        .setDuration(400)
        .setListener(Animator.AnimatorListener {
            onAnimationEnd = function()
                removeView(view)
            end
        })
        .start()
end

SnackerBar.__index = SnackerBar

function SnackerBar.build()
    local mSnackerBar = {}
    setmetatable(mSnackerBar, SnackerBar)
    mSnackerBar.view = loadlayout(layout)
    mSnackerBar.bckView = mSnackerBar.view.getChildAt(0)
    mSnackerBar.textView = mSnackerBar.bckView.getChildAt(0)
    mSnackerBar.actionView = mSnackerBar.bckView.getChildAt(1)

    local function animate(v, tx, dura)
        ValueAnimator()
            .ofFloat({ v.translationX, tx })
            .setDuration(dura)
            .addUpdateListener(ValueAnimator.AnimatorUpdateListener {
                onAnimationUpdate = function(p1)
                    local f = p1.animatedValue
                    v.translationX = f
                    v.alpha = 1 - math.abs(v.translationX) / w
                end
            })
            .addListener(ValueAnimator.AnimatorListener {
                onAnimationEnd = function()
                    if math.abs(tx) >= w then
                        removeView(mSnackerBar.view)
                    end
                end
            })
            .start()
    end

    local frx, p, v, fx = 0, 0, 0, 0
    mSnackerBar.bckView.setOnTouchListener(View.OnTouchListener {
        onTouch = function(view, event)
            if event.Action == event.ACTION_DOWN then
                mSnackerBar.shouldDismiss = false
                frx = event.x
                fx = event.x
            elseif event.Action == event.ACTION_MOVE then
                if math.abs(event.rawX - frx) >= 2 then
                    v = math.abs((frx - event.rawX) / (os.clock() - p) / 1000)
                end
                p = os.clock()
                frx = event.rawX
                view.translationX = frx - fx
                view.alpha = 1 - math.abs(view.translationX) / w
            elseif event.Action == event.ACTION_UP then
                mSnackerBar.shouldDismiss = true
                local tx = view.translationX
                if tx >= w / 5 then
                    animate(view, w, (w - tx) / v)
                elseif tx > 0 and tx < w / 5 then
                    animate(view, 0, tx / v)
                elseif tx <= -w / 5 then
                    animate(view, -w, (w + tx) / v)
                else
                    animate(view, 0, -tx / v)
                end
                fx = 0
            end
            return true
        end
    })
    return mSnackerBar
end

-- ========== 应用管理 ==========

--- 判断应用是否已安装
function 安装判断(a)
    local ok = pcall(function()
        activity.getPackageManager().getPackageInfo(a, 0)
    end)
    return ok
end
是否安装APP = 安装判断

--- 按包名启动应用
function 打开app(id)
    local manager = activity.getPackageManager()
    local open = manager.getLaunchIntentForPackage(id)
    if open then
        activity.startActivity(open)
    end
end

--- 按应用名称启动
function 启动应用(名称)
    for jdpuk in each(activity.packageManager.getInstalledApplications(0)) do
        if 名称 == activity.packageManager.getApplicationLabel(jdpuk) then
            activity.startActivity(
                activity.packageManager.getLaunchIntentForPackage(
                    jdpuk.packageName
                )
            )
            return
        end
    end
end

--- 卸载应用
function 卸载app(id)
    import "android.net.Uri"
    import "android.content.Intent"
    local uri = Uri.parse("package:" .. id)
    local intent = Intent(Intent.ACTION_DELETE, uri)
    activity.startActivity(intent)
end

--- 安装APK
function 安装app(id)
    import "android.net.Uri"
    import "android.content.Intent"
    local intent = Intent(Intent.ACTION_VIEW)
    intent.setDataAndType(
        Uri.parse("file://" .. id),
        "application/vnd.android.package-archive"
    )
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    activity.startActivity(intent)
end

--- 打开应用详情设置页
function 打开应用详情()
    import "android.net.Uri"
    import "android.content.Intent"
    import "android.provider.Settings"
    local intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
    intent.setData(Uri.parse("package:" .. activity.getPackageName()))
    activity.startActivityForResult(intent, 100)
end
设置权限 = 打开应用详情

--- 打开系统设置
function 打开系统设置()
    import "android.content.Intent"
    import "android.provider.Settings"
    return Intent(Settings.ACTION_SETTINGS)
end

--- 打开已安装应用列表
function 打开已下载软件列表()
    import "android.content.Intent"
    import "android.provider.Settings"
    local intent = Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)
    activity.startActivity(intent)
end

--- 清除应用数据
function 清除应用数据()
    os.execute("pm clear " .. activity.getPackageName())
end

--- 获取APK签名
function 获取签名(包名)
    local pi = activity.getPackageManager()
        .getPackageInfo(activity.getPackageName(), 64)
    if pi and pi.signatures and #pi.signatures > 0 then
        return tostring(pi.signatures[1].toCharsString())
    end
    return ""
end

-- ========== 网络/通信 ==========

--- 开启WiFi
function 开启WIFI()
    import "android.content.Context"
    import "android.net.wifi.WifiManager"
    local wifi = activity.getSystemService(Context.WIFI_SERVICE)
    if wifi then wifi.setWifiEnabled(true) end
end

--- 关闭WiFi
function 关闭WIFI()
    import "android.content.Context"
    import "android.net.wifi.WifiManager"
    local wifi = activity.getSystemService(Context.WIFI_SERVICE)
    if wifi then wifi.setWifiEnabled(false) end
end

--- 断开WiFi连接
function 断开网络()
    import "android.content.Context"
    import "android.net.wifi.WifiManager"
    local wifi = activity.getSystemService(Context.WIFI_SERVICE)
    if wifi then wifi.disconnect() end
end

--- 判断WiFi是否连接
function 判断WiFi是否连接()
    import "android.content.Context"
    import "android.net.ConnectivityManager"
    local cm = activity.getApplicationContext()
        .getSystemService(Context.CONNECTIVITY_SERVICE)
    if cm then
        local info = cm.getActiveNetworkInfo()
        return info ~= nil
    end
    return false
end

--- 发送短信
function 发送短信(a, b)
    import "android.telephony.SmsManager"
    SmsManager.getDefault().sendTextMessage(
        tostring(a), nil, tostring(b), nil, nil
    )
end

--- 分享文本
function 分享(a)
    import "android.content.Intent"
    local intent = Intent(Intent.ACTION_SEND)
    intent.setType("text/plain")
    intent.putExtra(Intent.EXTRA_SUBJECT, "分享")
    intent.putExtra(Intent.EXTRA_TEXT, tostring(a))
    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    activity.startActivity(
        Intent.createChooser(intent, "分享到:")
    )
end

--- 分享文件
function 分享文件(path)
    import "android.content.Intent"
    import "android.net.Uri"
    import "java.io.File"
    import "android.webkit.MimeTypeMap"
    local fileName = tostring(File(path).Name)
    local ext = fileName:match("%.(.+)$")
    local mime = MimeTypeMap.getSingleton()
        .getMimeTypeFromExtension(ext or "")
    local intent = Intent()
    intent.setAction(Intent.ACTION_SEND)
    intent.setType(mime or "*/*")
    intent.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(File(path)))
    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    activity.startActivity(Intent.createChooser(intent, "分享到:"))
end

--- 打开QQ聊天
function QQ聊天(a)
    import "android.net.Uri"
    import "android.content.Intent"
    local url = "mqqwpa://im/chat?chat_type=wpa&uin=" .. a
    activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
end

--- 加QQ群
function 加群(a)
    import "android.net.Uri"
    import "android.content.Intent"
    local url = "mqqapi://card/show_pslcard?src_type=internal&version=1&uin="
        .. a .. "&card_type=group&source=qrcode"
    activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
end

--- 系统下载文件
function 系统下载文件(url, destDir, fileName)
    import "android.app.DownloadManager"
    import "android.content.Context"
    import "android.net.Uri"
    local dm = activity.getSystemService(Context.DOWNLOAD_SERVICE)
    local uri = Uri.parse(url)
    local request = DownloadManager.Request(uri)
    request.setAllowedNetworkTypes(
        DownloadManager.Request.NETWORK_MOBILE |
        DownloadManager.Request.NETWORK_WIFI
    )
    request.setDestinationInExternalPublicDir(destDir, fileName)
    request.setNotificationVisibility(
        DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
    )
    dm.enqueue(request)
end

-- ========== 浏览器/WebView ==========

--- 设置WebViewClient回调
function 浏览器(id, 链接即将跳转事件, 网页加载前事件, 网页加载完成)
    id.setWebViewClient {
        shouldOverrideUrlLoading = function(view, url)
            if 链接即将跳转事件 then
                pcall(loadstring(链接即将跳转事件))
            end
        end,
        onPageStarted = function(view, url, favicon)
            if 网页加载前事件 then
                pcall(loadstring(网页加载前事件))
            end
        end,
        onPageFinished = function(view, url)
            if 网页加载完成 then
                pcall(loadstring(网页加载完成))
            end
        end
    }
end

--- 长按保存网页图片
function 保存网页图片(浏览器id)
    import "android.app.AlertDialog"
    import "android.app.DownloadManager"
    import "android.content.Context"
    import "android.net.Uri"
    浏览器id.setOnLongClickListener(View.OnLongClickListener {
        onLongClick = function(v)
            local result = v.getHitTestResult()
            local mtype = result.getType()
            if mtype == WebView.HitTestResult.IMAGE_TYPE then
                local url = result.getExtra()
                AlertDialog.Builder(activity)
                    .setTitle("提示")
                    .setMessage("是否保存该图片？")
                    .setPositiveButton("确定", {
                        onClick = function()
                            local dm = activity.getSystemService(
                                Context.DOWNLOAD_SERVICE
                            )
                            local fileName = "picture_" .. os.time()
                            local request = DownloadManager.Request(
                                Uri.parse(url)
                            )
                            request.setAllowedNetworkTypes(
                                DownloadManager.Request.NETWORK_MOBILE |
                                DownloadManager.Request.NETWORK_WIFI
                            )
                            request.setDestinationInExternalPublicDir(
                                "Download", fileName
                            )
                            request.setTitle(fileName)
                            request.setNotificationVisibility(
                                DownloadManager.Request
                                    .VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                            )
                            dm.enqueue(request)
                        end
                    })
                    .show()
            end
            return true
        end
    })
end

-- ========== 多媒体播放 ==========

--- 播放本地音频
function 播放本地音乐(id)
    import "android.net.Uri"
    import "android.content.Intent"
    local intent = Intent(Intent.ACTION_VIEW)
    intent.setDataAndType(Uri.parse("file://" .. id), "audio/mp3")
    activity.startActivity(intent)
end

--- 在线播放音频
function 在线播放音乐(id)
    import "android.net.Uri"
    import "android.content.Intent"
    local intent = Intent(Intent.ACTION_VIEW)
    intent.setDataAndType(Uri.parse(id), "audio/mp3")
    activity.startActivity(intent)
end

--- 播放本地视频
function 播放本地视频(id)
    import "android.net.Uri"
    import "android.content.Intent"
    local intent = Intent(Intent.ACTION_VIEW)
    intent.setDataAndType(Uri.parse("file://" .. id), "video/mp4")
    activity.startActivity(intent)
end

--- 在线播放视频
function 在线播放视频(id)
    import "android.net.Uri"
    import "android.content.Intent"
    local intent = Intent(Intent.ACTION_VIEW)
    intent.setDataAndType(Uri.parse(id), "video/mp4")
    activity.startActivity(intent)
end

-- ========== 系统功能 ==========

--- 获取剪贴板内容
function 获取剪切板()
    import "android.content.Context"
    local cb = activity.getSystemService(Context.CLIPBOARD_SERVICE)
    if cb and cb.getText then
        return cb.getText()
    end
    return ""
end

--- 写入剪贴板
function 写入剪切板(a)
    import "android.content.Context"
    local cb = activity.getSystemService(Context.CLIPBOARD_SERVICE)
    if cb and cb.setText then
        cb.setText(tostring(a))
    end
end

--- 判断悬浮窗权限
function 判断悬浮窗权限()
    import "android.provider.Settings"
    if Build.VERSION.SDK_INT >= 23 then
        return Settings.canDrawOverlays(activity)
    end
    return true
end

--- 请求悬浮窗权限
function 获取悬浮窗权限()
    import "android.net.Uri"
    import "android.content.Intent"
    import "android.provider.Settings"
    local intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
    intent.setData(Uri.parse("package:" .. activity.getPackageName()))
    activity.startActivityForResult(intent, 100)
end

--- 判断Root权限
function 判断root权限()
    local root = RootUtil()
    return root.haveRoot()
end

--- 请求忽略电池优化
function ignoreBatteryOptimization()
    import "android.content.Intent"
    import "android.net.Uri"
    import "android.provider.Settings"
    if Build.VERSION.SDK_INT >= Build.VERSION_CODES.M then
        local pm = activity.getSystemService(activity.POWER_SERVICE)
        local hasIgnored = pm.isIgnoringBatteryOptimizations(
            activity.getPackageName()
        )
        if not hasIgnored then
            local intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
            )
            intent.setData(
                Uri.parse("package:" .. activity.getPackageName())
            )
            activity.startActivity(intent)
        end
    end
end

-- ========== VPN检测 ==========

--- 检测VPN状态并回调
function 检测VPN状态(有VPN回调, 无VPN回调)
    import "java.net.NetworkInterface"
    import "java.util.Collections"
    thread(function()
        while true do
            local vpnDetected = false
            local niList = NetworkInterface.getNetworkInterfaces()
            if niList ~= nil then
                local it = Collections.list(niList).iterator()
                while it.hasNext() do
                    local intf = it.next()
                    if intf.isUp() and
                        intf.getInterfaceAddresses().size() ~= 0 then
                        local name = intf.getName()
                        if name == "tun0" or name == "ppp0" then
                            vpnDetected = true
                            break
                        end
                    end
                end
            end
            if vpnDetected then
                if 有VPN回调 then 有VPN回调() end
            else
                if 无VPN回调 then 无VPN回调() end
            end
            Thread.sleep(1000)
        end
    end)
end

--- 禁止VPN（检测到VPN则关闭应用）
function 禁止VPN()
    检测VPN状态(
        function() activity.finish() end,
        function() end
    )
end

-- ========== 文件选择器 ==========

--- 选择文件夹路径
function 选择路径(StartPath, callback)
    import "android.widget.ListView"
    import "android.widget.TextView"
    import "android.widget.LinearLayout"
    import "android.app.AlertDialog"
    import "android.widget.ArrayAdapter"
    import "java.io.File"

    local lv = ListView(activity)
    lv.setFastScrollEnabled(true)
    local cp = TextView(activity)
    local lay = LinearLayout(activity)
    lay.setOrientation(1)
    lay.addView(cp)
    lay.addView(lv)

    local dialog = AlertDialog.Builder(activity)
        .setTitle("选择路径")
        .setPositiveButton("确定", {
            onClick = function()
                if callback then callback(tostring(cp.Text)) end
            end
        })
        .setNegativeButton("取消", nil)
        .setView(lay)
        .show()

    local adp = ArrayAdapter(activity, android.R.layout.simple_list_item_1)
    lv.setAdapter(adp)

    local function SetItem(path)
        path = tostring(path)
        adp.clear()
        cp.Text = path
        if path ~= "/" then
            adp.add("../")
        end
        local files = File(path).listFiles()
        local ls = {}
        if files ~= nil then
            ls = luajava.astable(files)
            table.sort(ls, function(a, b)
                return (a.isDirectory() ~= b.isDirectory() and a.isDirectory())
                    or ((a.isDirectory() == b.isDirectory()) and a.Name < b.Name)
            end)
        end
        for _, c in ipairs(ls) do
            if c.isDirectory() then
                adp.add(c.Name .. "/")
            end
        end
    end

    lv.onItemClick = function(l, v, p, s)
        local 项目 = tostring(v.Text)
        local 路径对象
        if tostring(cp.Text) == "/" then
            路径对象 = ls[p + 1]
        else
            路径对象 = ls[p]
        end
        if 项目 == "../" then
            SetItem(File(cp.Text).getParentFile())
        elseif 路径对象 and 路径对象.isDirectory() then
            SetItem(路径对象)
        elseif 路径对象 and 路径对象.isFile() then
            if callback then callback(tostring(路径对象)) end
            dialog.hide()
        end
    end

    SetItem(StartPath)
end

--- 选择文件
function 选择文件(StartPath, callback)
    import "android.widget.ListView"
    import "android.widget.TextView"
    import "android.widget.LinearLayout"
    import "android.app.AlertDialog"
    import "android.widget.ArrayAdapter"
    import "java.io.File"

    local lv = ListView(activity)
    lv.setFastScrollEnabled(true)
    local cp = TextView(activity)
    local lay = LinearLayout(activity)
    lay.setOrientation(1)
    lay.addView(cp)
    lay.addView(lv)

    local dialog = AlertDialog.Builder(activity)
        .setTitle("选择文件")
        .setView(lay)
        .show()

    local adp = ArrayAdapter(activity, android.R.layout.simple_list_item_1)
    lv.setAdapter(adp)

    local function SetItem(path)
        path = tostring(path)
        adp.clear()
        cp.Text = path
        if path ~= "/" then
            adp.add("../")
        end
        local files = File(path).listFiles()
        local ls = {}
        if files ~= nil then
            ls = luajava.astable(files)
            table.sort(ls, function(a, b)
                return (a.isDirectory() ~= b.isDirectory() and a.isDirectory())
                    or ((a.isDirectory() == b.isDirectory()) and a.Name < b.Name)
            end)
        end
        for _, c in ipairs(ls) do
            if c.isDirectory() then
                adp.add(c.Name .. "/")
            else
                adp.add(c.Name)
            end
        end
    end

    lv.onItemClick = function(l, v, p, s)
        local 项目 = tostring(v.Text)
        local 路径对象
        if tostring(cp.Text) == "/" then
            路径对象 = ls[p + 1]
        else
            路径对象 = ls[p]
        end
        if 项目 == "../" then
            SetItem(File(cp.Text).getParentFile())
        elseif 路径对象 and 路径对象.isDirectory() then
            SetItem(路径对象)
        elseif 路径对象 and 路径对象.isFile() then
            if callback then callback(tostring(路径对象)) end
            dialog.hide()
        end
    end

    SetItem(StartPath)
end

-- ========== 图库选择 ==========

--- 调用图库选择图片
function 调用图库(callback)
    import "android.content.Intent"
    import "android.provider.MediaStore"
    import "android.graphics.BitmapFactory"
    local intent = Intent(Intent.ACTION_PICK)
    intent.setType("image/*")
    activity.startActivityForResult(intent, 1)

    function onActivityResult(requestCode, resultCode, intent)
        if intent then
            local cursor = activity.getContentResolver()
                .query(intent.getData(), nil, nil, nil, nil)
            if cursor then
                cursor.moveToFirst()
                local idx = cursor.getColumnIndex(
                    MediaStore.Images.ImageColumns.DATA
                )
                local fileSrc = cursor.getString(idx)
                cursor.close()
                if callback then callback(tostring(fileSrc)) end
            end
        end
    end
end

--- 调用图库选择视频
function 调用图库选择视频(callback)
    import "android.content.Intent"
    import "android.provider.MediaStore"
    import "android.graphics.BitmapFactory"
    local intent = Intent(Intent.ACTION_PICK)
    intent.setType("video/*")
    activity.startActivityForResult(intent, 1)

    function onActivityResult(requestCode, resultCode, intent)
        if intent then
            local cursor = activity.getContentResolver()
                .query(intent.getData(), nil, nil, nil, nil)
            if cursor then
                cursor.moveToFirst()
                local idx = cursor.getColumnIndex(
                    MediaStore.Images.ImageColumns.DATA
                )
                local fileSrc = cursor.getString(idx)
                cursor.close()
                if callback then callback(tostring(fileSrc)) end
            end
        end
    end
end

-- ========== 截图 ==========

--- 截取当前屏幕并保存
function 截图(截图目录, 截图文件名)
    import "java.io.File"
    import "java.io.FileOutputStream"
    import "android.content.Intent"
    import "android.net.Uri"
    import "android.graphics.Bitmap"
    local 截图控件 = activity.getDecorView()
    截图控件.setDrawingCacheEnabled(false)
    截图控件.setDrawingCacheEnabled(true)
    截图控件.destroyDrawingCache()
    截图控件.buildDrawingCache()
    local drawingCache = 截图控件.getDrawingCache()
    if drawingCache == nil then
        print("截图失败")
        return false
    end
    local bitmap = Bitmap.createBitmap(drawingCache)
    local directory = File(截图目录)
    if not directory.exists() then
        directory.mkdirs()
    end
    local file = File(截图目录, 截图文件名)
    local fos = FileOutputStream(file)
    bitmap.compress(Bitmap.CompressFormat.JPEG, 100, fos)
    fos.flush()
    fos.close()
    -- 通知媒体库更新
    local intent = Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE)
    intent.setData(Uri.fromFile(file))
    activity.sendBroadcast(intent)
    print("已保存到 " .. 截图目录 .. "/" .. 截图文件名)
    return true
end

-- ========== 代码工具 ==========

--- Lua代码语法高亮
function 代码高亮(edit, 要高亮的代码)
    import "android.text.style.ForegroundColorSpan"
    import "android.text.Spanned"
    for k, v in pairs(_G) do
        要高亮的代码[k] = 0xff0000ff
    end

    local function highlight(ss)
        local str = tostring(ss)
        for s, e, c in str:gfind("(%w+)") do
            local clr = 要高亮的代码[c]
            if clr then
                ss.setSpan(
                    ForegroundColorSpan(clr),
                    utf8.len(str, 1, s) - 1,
                    utf8.len(str, 1, e),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            end
        end
        return ss
    end

    edit.addTextChangedListener {
        onTextChanged = function()
            highlight(edit.getText())
        end
    }
    highlight(edit.getText())
end

--- 去除Lua注释
function 去除注释(str)
    local str_arr = {}
    local len = utf8.len(str)
    local pos = 0

    local function eat()
        pos = pos + 1
        return pos <= len
    end

    local function look(delta)
        delta = pos + (delta or 0)
        return utf8.sub(str, delta, delta)
    end

    local function get()
        eat()
        return look()
    end

    local function skip()
        eat()
        if look() == "[" and get() == "[" then
            while true do
                if (look() == "]" and get() == "]") or not eat() then
                    break
                end
            end
        else
            while true do
                if look() == "\n" or not eat() then
                    break
                end
            end
        end
    end

    while pos < len do
        local t = look()
        if t == "-" and get() == "-" then
            skip()
        else
            str_arr[#str_arr + 1] = t
        end
        eat()
    end
    return table.concat(str_arr)
end

--- 编译Lua文件为字节码
function 编译文件(路径)
    local f = io.open(路径, "r")
    if not f then return false end
    local code = f:read("*a")
    f:close()
    local bytecode = string.dump(loadstring(code))
    local out = io.open(路径 .. ".Lua", "w")
    if out then
        out:write(bytecode)
        out:close()
        return true
    end
    return false
end

-- ========== 文件监听 ==========

--- 监听文件变化
function 文件监听变化(路径)
    local lfo = LuaFileObserver(路径)
    lfo.startWatching()
    lfo.onEvent = function(事件类型, 文件名)
        if 事件类型 == LuaFileObserver.ACCESS then
            print(文件名 .. " 文件被访问")
        elseif 事件类型 == LuaFileObserver.MODIFY then
            print(文件名 .. " 文件被改动")
        elseif 事件类型 == LuaFileObserver.ATTRIB then
            print(文件名 .. " 属性改动")
        end
    end
end

-- ========== 二进制执行 ==========

--- 执行二进制文件（带Root检测）
function 执行二进制(a, b)
    local 路径 = activity.getLuaDir(a)
    if activity.getLuaDir() == "/data/user/0/" .. activity.getPackageName() .. "/files"
        or string.find(activity.getLuaDir(), "/sdcard/AndLua/project/") then
        os.execute("su -c chmod 777 " .. 路径)
        Runtime.getRuntime().exec("su -c " .. 路径)
    else
        os.execute("chmod 777 " .. 路径)
        Runtime.getRuntime().exec(路径)
    end
    if b then 提示(b) end
end

--- 结束二进制进程
function 结束二进制(文件名, 提示信息)
    if os.execute("su") == true then
        import "su"
        su("killall -9 " .. 文件名)
    else
        os.execute("pkill -9 " .. 文件名)
    end
    if 提示信息 then 提示(提示信息) end
end

-- ========== 波纹效果 ==========

--- 波纹效果（圆/方）
function 高级波纹(id, lx, color)
    import "android.content.res.ColorStateList"
    xpcall(function()
        local ripple = activity.obtainStyledAttributes(
            { android.R.attr.selectableItemBackgroundBorderless }
        ).getResourceId(0, 0)
        local ripples = activity.obtainStyledAttributes(
            { android.R.attr.selectableItemBackground }
        ).getResourceId(0, 0)
        for _, content in ipairs(id) do
            if lx == "圆" then
                content.setBackgroundDrawable(
                    activity.Resources.getDrawable(ripple).setColor(
                        ColorStateList(
                            int[0].class { int {} },
                            int { color }
                        )
                    )
                )
            elseif lx == "方" then
                content.setBackgroundDrawable(
                    activity.Resources.getDrawable(ripples).setColor(
                        ColorStateList(
                            int[0].class { int {} },
                            int { color }
                        )
                    )
                )
            end
        end
    end, function(e) end)
end

-- ========== 其他 ==========

--- 有道翻译（英文→中文）
function Json解析有道翻译(英文字母翻译成中文, 回调)
    local function Translate(str)
        local body = import("http").get(
            "http://fanyi.youdao.com/translate?&doctype=json&type=AUTO&i="
            .. tostring(str)
        )
        return import("json").decode(body)
    end
    local result = Translate(英文字母翻译成中文)
    if result and result["translateResult"]
        and result["translateResult"][1]
        and result["translateResult"][1][1]
        and result["translateResult"][1][1]["tgt"] then
        if 回调 then
            回调(tostring(result["translateResult"][1][1]["tgt"]))
        end
    end
end

--- 打印网速
function 打印网速()
    local function update(s)
        print(s .. " k/s")
    end
    local function f()
        require "import"
        import "android.net.TrafficStats"
        local s = TrafficStats.getTotalRxBytes()
        Thread.sleep(500)
        call("update", (TrafficStats.getTotalRxBytes() - s) * 2 / 1000)
    end
    timer(f, 0, 1000)
end

--- 悬浮按钮
function 悬浮按钮(ID, 父布局, 图片, 颜色, 边距, 事件)
    import "android.widget.RelativeLayout"
    import "android.widget.LinearLayout"
    import "android.widget.ImageView"
    import "androidx.cardview.widget.CardView"
    local 布局 = {
        RelativeLayout,
        layout_height = "match_parent",
        layout_width = "match_parent",
        {
            CardView,
            layout_alignParentBottom = "true",
            layout_width = "56dp",
            layout_height = "56dp",
            backgroundColor = 颜色,
            layout_alignParentRight = "true",
            layout_margin = 边距,
            CardElevation = "4dp",
            radius = "28dp",
            id = ID,
            {
                LinearLayout,
                layout_width = "74dp",
                layout_height = "74dp",
                style = "?android:attr/buttonBarButtonStyle",
                id = "button",
                layout_gravity = "center",
                onClick = 事件,
                {
                    ImageView,
                    layout_width = "25dp",
                    layout_height = "25dp",
                    src = 图片,
                    layout_gravity = "center",
                    colorFilter = "#ffffffff",
                },
            },
        },
    }
    父布局.addView(loadlayout(布局))
end

--- 退出程序
function 宇宙超级噼里啪啦的卡的退出()
    os.exit()
end

-- ========== 侧滑菜单 ==========

--- 关闭侧滑菜单
function 关闭侧滑()
    if ch then ch.closeDrawer(3) end
end

--- 打开侧滑菜单
function 打开侧滑()
    if ch then ch.openDrawer(3) end
end