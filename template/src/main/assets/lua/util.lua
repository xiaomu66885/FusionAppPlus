local util={}

util.getR=function(context)
    if context.getPackageName()=="com.android.aluaide" then
        return luajava.bindClass "com.android.aluaide.R"
    else
        return luajava.bindClass "com.android.aluaide.core.R"
    end
end

return util