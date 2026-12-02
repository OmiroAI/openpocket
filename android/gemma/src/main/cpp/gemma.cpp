#include <jni.h>
#include "llama.h"
#include <algorithm>
#include <cmath>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

// The Java worker owns the model for the whole recording; each section starts a fresh context.
extern "C" JNIEXPORT jlong JNICALL Java_ai_omiro_openpocket_Gemma_open(JNIEnv *env,jclass,jstring file) {
    static std::once_flag initialized;
    std::call_once(initialized, llama_backend_init);
    auto params=llama_model_default_params();
    params.n_gpu_layers=0;
    const char *path=env->GetStringUTFChars(file,nullptr);
    if(!path)return 0;
    auto *model=llama_model_load_from_file(path,params);
    env->ReleaseStringUTFChars(file,path);
    return reinterpret_cast<jlong>(model);
}

extern "C" JNIEXPORT void JNICALL Java_ai_omiro_openpocket_Gemma_closeModel(JNIEnv *,jclass,jlong handle) {
    llama_model_free(reinterpret_cast<llama_model *>(handle));
}

extern "C" JNIEXPORT jbyteArray JNICALL Java_ai_omiro_openpocket_Gemma_generate(JNIEnv *env,jclass,jlong handle,jbyteArray input,jboolean overview) {
    auto *model=reinterpret_cast<llama_model *>(handle);
    const auto *vocab=llama_model_get_vocab(model);
    std::string prompt(env->GetArrayLength(input),' ');
    env->GetByteArrayRegion(input,0,prompt.size(),reinterpret_cast<jbyte *>(prompt.data()));
    int count=-llama_tokenize(vocab,prompt.data(),prompt.size(),nullptr,0,true,true);
    constexpr int budget=256;
    if(count<=0 || count+budget>32768)return nullptr;
    std::vector<llama_token> tokens(count);
    if(llama_tokenize(vocab,prompt.data(),prompt.size(),tokens.data(),count,true,true)!=count)return nullptr;
    auto params=llama_context_default_params();
    params.n_ctx=count+budget;
    params.n_batch=256;
    params.n_threads=4;
    params.n_threads_batch=4;
    std::unique_ptr<llama_context,decltype(&llama_free)> ctx(llama_init_from_model(model,params),llama_free);
    if(!ctx)return nullptr;
    for(int i=0;i<count;i+=params.n_batch){
        auto batch=llama_batch_get_one(tokens.data()+i,std::min(count-i,static_cast<int>(params.n_batch)));
        if(llama_decode(ctx.get(),batch)!=0)return nullptr;
    }
    std::unique_ptr<llama_sampler,decltype(&llama_sampler_free)> sampler(
        llama_sampler_chain_init(llama_sampler_chain_default_params()),llama_sampler_free);
    llama_sampler *constraint=nullptr;
    if(overview){
        const char *grammar=R"GBNF(root ::= "{" ws "\"category\"" ws ":" ws ("\"note\"" | "\"discussion\"" | "\"meeting\"") ws "," ws "\"title\"" ws ":" ws value ws "," ws "\"description\"" ws ":" ws value ws "}"
value ::= "\"" ([^"\\\x00-\x1f] | "\\" ["\\/])* "\""
ws ::= [ \t\n\r]*
)GBNF";
        constraint=llama_sampler_init_grammar(vocab,grammar,"root");
        if(!constraint)return nullptr;
        llama_sampler_chain_add(sampler.get(),constraint);
    }
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_greedy());
    std::string result;
    for(int i=0;i<budget;i++){
        // In greedy mode the highest logit is already the answer if the grammar allows it.
        // Check that token first to avoid filtering Gemma's entire vocabulary on every step.
        const float *logits=llama_get_logits_ith(ctx.get(),-1);
        if(!logits)return nullptr;
        llama_token token=std::max_element(logits,logits+llama_vocab_n_tokens(vocab))-logits;
        llama_token_data best{token,logits[token],0};
        llama_token_data_array candidate{&best,1,-1,false};
        if(constraint)llama_sampler_apply(constraint,&candidate);
        if(!std::isfinite(best.logit))token=llama_sampler_sample(sampler.get(),ctx.get(),-1);
        else llama_sampler_accept(sampler.get(),token);
        if(llama_vocab_is_eog(vocab,token))break;
        char piece[512];
        int size=llama_token_to_piece(vocab,token,piece,sizeof(piece),0,false);
        if(size<0)return nullptr;
        result.append(piece,size);
        if(llama_decode(ctx.get(),llama_batch_get_one(&token,1))!=0)return nullptr;
    }
    jbyteArray bytes=env->NewByteArray(result.size());
    if(bytes)env->SetByteArrayRegion(bytes,0,result.size(),reinterpret_cast<const jbyte *>(result.data()));
    return bytes;
}
