local bindClass = luajava.bindClass
local Bundle = bindClass"android.os.Bundle"
local Intent = bindClass"android.content.Intent"
local Activity = bindClass"android.app.Activity"
local cjson = require "cjson"

-- 错误码与错误信息映射表
local ErrorMessages = {
  [ - 1] = "登录失败或用户取消",
  [ - 2] = "QQ未安装",
  [ - 3] = "JSON解析失败",
  [ - 4] = "无效参数: appeid不能为空"
}

-- 全局回调表，用于存储登录回调函数
local qqLoginCallbacks = {}

-- 全局Activity结果处理函数
function onActivityResult(requestCode, resultCode, data)
  -- 仅处理特定请求码
  if requestCode == 1726 then
    local callback = qqLoginCallbacks[1726]
    qqLoginCallbacks[1726] = nil-- 使用后清除回调

    if not callback or type(callback) ~= "function" then
      return -- 无有效回调则退出
    end

    -- 检查登录是否成功
    if resultCode == Activity.RESULT_OK and data then
      -- 安全获取响应数据
      local extras = data.getExtras()
      local response = extras and extras.getString("key_response")

      if response then
        -- 解析JSON响应
        local ok, result = pcall(cjson.decode, response)
        if not ok or not result then
          callback( - 3, ErrorMessages[ - 3])
          return
        end

        -- 获取必需参数
        local appeid = activity.getSharedData("appeid")
        local openid = result.openid

        if appeid and openid then
          callback(200, openid)
        end
      else
        callback( - 1, ErrorMessages[ - 1])
      end
    else
      callback( - 1, ErrorMessages[ - 1])
    end
  end
end

-- 启动QQ登录的Activity
local function startLoginActivity(packageName, intent, callback)
  local Class_Activity = "com.tencent.open.agent.AgentActivity"
  intent.setClassName(packageName, Class_Activity)

  -- 保存回调函数
  qqLoginCallbacks[1726] = callback

  -- 启动登录Activity
  activity.startActivityForResult(intent, 1726)-- 1726为自定义请求码
end

-- QQ登录主函数
-- @param appeid 应用ID
-- @param callback 登录结果回调函数(code, json)
function Login(appeid, callback)
  if not callback or type(callback) ~= "function" then
    return -- 无有效回调则退出
  end

  appeid = tostring(appeid)
  if appeid == "" then
    callback( - 4, ErrorMessages[ - 4])
    return
  end

  -- 构建登录请求参数
  local bundle = Bundle()
  bundle.putString("format", "json")
  bundle.putString("client_id", appeid)

  local bundle2 = Bundle()
  bundle2.putBundle("key_params", bundle)
  bundle2.putString("appeid", appeid)
  bundle2.putString("key_request_code", "11101")
  bundle2.putString("key_action", "action_login")

  local intent = Intent()
  intent.putExtras(bundle2)
  activity.setSharedData("appeid", appeid)-- 保存appeid供后续使用

  -- 检查QQ是否安装
  local packageManager = activity.getPackageManager()
  local ok, _ = pcall(packageManager.getPackageInfo, "com.tencent.mobileqq", 0)

  if ok then
    startLoginActivity("com.tencent.mobileqq", intent, callback)
  else
    callback( - 2, ErrorMessages[ - 2])
  end
end

return {
  Login = Login
}