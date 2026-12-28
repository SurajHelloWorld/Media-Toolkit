#include <libraw/libraw.h>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>

int main(int argc,char** argv) {
 if(argc!=3 && argc!=8) return 1;
 LibRaw raw;
 auto& p=raw.imgdata.params;
 p.output_bps=16;
 p.output_tiff=1;
 p.output_color=1;
 p.use_camera_wb=1;
 p.no_auto_bright=1;
 if(raw.open_file(argv[1]))return 2;
 auto& sensor=raw.imgdata.idata;
 auto& sz=raw.imgdata.sizes;
 if(!sensor.raw_count || !sz.width || !sz.height || 1LL*sz.raw_width*sz.raw_height>90000000)return 3;
 if(argc==3){
   if(raw.adjust_sizes_info_only())return 4;
   printf("%u %u %.64s %.64s\n",sz.iwidth,sz.iheight,sensor.make,sensor.model);
   return 0;
 }
 p.half_size=atoi(argv[3])!=0;
 p.use_auto_wb=atoi(argv[4])!=0;
 p.use_camera_wb=!p.use_auto_wb;
 p.bright=std::pow(2.0,atof(argv[5]));
 p.user_qual=atoi(argv[6]);
 p.highlight=atoi(argv[7]);
 if(raw.unpack() || raw.dcraw_process())return 5;
 return raw.dcraw_ppm_tiff_writer(argv[2])?6:0;
}
