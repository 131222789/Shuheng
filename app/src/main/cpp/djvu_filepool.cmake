# Shuheng Stage 10.6.2: build a modified copy; never alter the verified upstream archive.
# In the upstream filename constructor, retain the private file solely as main DataPool.
# Use the same synthetic URL and stream dispatch as ddjvu_document_create, so no
# fileflag-based access to arbitrary local component paths is allowed.
function(shuheng_djvu_filepool source output)
    file(READ "${source}" contents)
    set(anchor "d->fileflag = true;")
    # CMake list semantics split semicolons, so count occurrences by length instead.
    string(REPLACE "${anchor}" "" removed "${contents}")
    string(LENGTH "${contents}" before)
    string(LENGTH "${removed}" after)
    string(LENGTH "${anchor}" anchor_len)
    math(EXPR difference "${before}-${after}")
    if(NOT difference EQUAL anchor_len)
        message(FATAL_ERROR "Unexpected DjVuLibre filename constructor; refusing to enable unrestricted disk access")
    endif()
    string(FIND "${contents}" "ddjvu_document_create_by_filename_imp" constructor)
    string(FIND "${contents}" "${anchor}" anchor_position)
    string(FIND "${contents}" "ddjvu_document_create_by_filename_utf8" wrapper)
    if(constructor LESS 0 OR anchor_position LESS constructor OR wrapper LESS anchor_position)
        message(FATAL_ERROR "Unexpected DjVuLibre filename constructor location")
    endif()
    set(replacement [=[/* Shuheng 10.6.2: only main data source is backed by the private local file. */
      d->streams[0] = DataPool::create(gurl);
      d->fileflag = false;
      GUTF8String shuheng_url;
      shuheng_url.format("ddjvu:///doc%d/index.djvu", ++(ctx->uniqueid));
      gurl = GURL(shuheng_url);]=])
    string(REPLACE "${anchor}" "${replacement}" patched "${contents}")
    # Shuheng-only entry point: linking an unmodified library must fail.
    string(APPEND patched [=[

extern "C" DDJVUAPI ddjvu_document_t *
shuheng_ddjvu_document_create_disk(ddjvu_context_t *ctx, const char *filename)
{
  return ddjvu_document_create_by_filename_imp(ctx, filename, 0, 1);
}
]=])
    # Avoid re-triggering Ninja; the original library sources remain untouched.
    set(previous "")
    if(EXISTS "${output}")
        file(READ "${output}" previous)
    endif()
    if(NOT EXISTS "${output}" OR NOT "${previous}" STREQUAL "${patched}")
        file(WRITE "${output}" "${patched}")
    endif()
endfunction()
