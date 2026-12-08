#include "sxtwl.h"
#include <iostream>
#include <iomanip>
#include <memory>
#include <sstream>
#include <string>

static void gz(GZ p) {std::cout << '[' << int(p.tg) << ',' << int(p.dz) << ']';}
int main() {
    std::cout << std::setprecision(15) << "{\"rows\":[";
    int y,m,d,h,minute,second;std::string id;bool first=true;
    while(std::cin>>id>>y>>m>>d>>h>>minute>>second) {
        std::unique_ptr<Day> day(sxtwl::fromSolar(y,m,d));
        if(!first)std::cout<<',';first=false;
        std::cout<<"{\"id\":\""<<id<<"\",\"pillars\":[";
        gz(day->getYearGZ(false));std::cout<<',';gz(day->getMonthGZ());std::cout<<',';
        gz(day->getDayGZ());std::cout<<',';gz(day->getHourGZ(h));
        std::cout<<"],\"lunar\":["<<day->getLunarYear()<<','<<(day->isLunarLeap()?-1:1)*int(day->getLunarMonth())<<','<<day->getLunarDay()<<"]}";
    }
    std::cout<<"],\"terms\":[";first=true;
    for(int year:{1901,2000,2024,2057,2100})for(auto term:sxtwl::getJieQiByYear(year)) {
        if(!first)std::cout<<',';first=false;
        auto t=sxtwl::JD2DD(term.jd);
        std::cout<<"{\"year\":"<<year<<",\"index\":"<<int(term.jqIndex)<<",\"jd\":"<<term.jd
            <<",\"clock\":["<<t.Y<<','<<t.M<<','<<t.D<<','<<t.h<<','<<t.m<<','<<t.s<<"]}";
    }
    auto leap=std::unique_ptr<Day>(sxtwl::fromLunar(2023,2,1,true));
    auto invalid=std::unique_ptr<Day>(sxtwl::fromSolar(2023,2,29));
    std::cout<<"],\"leap\":["<<leap->getSolarYear()<<','<<int(leap->getSolarMonth())<<','<<leap->getSolarDay()
        <<"],\"invalidDateResult\":["<<invalid->getSolarYear()<<','<<int(invalid->getSolarMonth())<<','<<invalid->getSolarDay()<<"]}\n";
}
