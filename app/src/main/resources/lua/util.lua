local util={}

util.getR=function(context)
    return luajava.bindClass "com.android.aluaide.R"
end

return util
