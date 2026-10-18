package cn.yanxu.study.engine

object CppExamples {
    fun forNode(id:String):String = when(id.substringAfterLast('-').toIntOrNull()) {
        67->"#include <iostream>\nint main(){ int a,b; std::cin>>a>>b; std::cout<<a+b; }\n输入：2 3；预期：5。改成负数再试一次。"
        68->"#include <iostream>\nint main(){ std::cout<<5/2<<' '<<5/2.0; }\n先预测，再核对：2 2.5。"
        69->"#include <iostream>\nint main(){ int n; std::cin>>n; if(n>0)std::cout<<1; else std::cout<<0; }\n输入0，输出0；输入1，输出1。"
        70->"#include <iostream>\nint main(){ int sum=0; for(int i=1;i<=5;++i)sum+=i; std::cout<<sum; }\n预期15；把上界改成0再检查。"
        71->"#include <iostream>\nint twice(int x){ return 2*x; }\nint main(){ int a=3; std::cout<<twice(a)<<' '<<a; }\n预期6 3。改成twice(0)验证；解释形参为何不改变a。"
        72->"#include <iostream>\nint main(){ int a[3]={2,4,6}; for(int i=0;i<3;++i)std::cout<<a[i]<<' '; }\n预期2 4 6。写下合法下标0、1、2；不可运行a[3]，越界没有确定结果。"
        73->"#include <iostream>\n#include <string>\nint main(){ std::string s; std::getline(std::cin,s); std::cout<<s.size(); }\n输入a b，预期3；输入空行预期0。解释getline与cin>>s区别。"
        74->"#include <iostream>\nint main(){ int x=3; int* p=&x; *p=7; std::cout<<x; }\n预期7。画出p指向x，再将*p改成0；禁止解引用空指针。"
        75->"#include <iostream>\nvoid inc(int& x){ ++x; }\nint main(){ int a=3; inc(a); std::cout<<a; }\n预期4。把形参改成int x再预测3；比较引用与值传递。"
        76->"#include <iostream>\nstruct Point { int x; int y; };\nint main(){ Point p{2,3}; std::cout<<p.x+p.y; }\n预期5。把p改为{0,0}验证0；说明对象与成员关系。"
        77->"#include <iostream>\n#include <memory>\nint main(){ auto p=std::make_unique<int>(5); std::cout<<*p; }\nC++14编译，预期5。离开作用域自动释放；不要返回局部变量地址或重复delete。"
        78->"#include <iostream>\nint sum(int n){ if(n==0)return 0; return n+sum(n-1); }\nint main(){ std::cout<<sum(3)<<' '<<sum(0); }\n预期6 0。手画3→2→1→0调用栈；本例前提n>=0。"
        79->"#include <iostream>\n#include <vector>\n#include <algorithm>\nint main(){ std::vector<int> a{3,1,2}; std::sort(a.begin(),a.end()); for(int x:a)std::cout<<x; }\n预期123。换成空vector验证；解释半开区间[begin,end)。"
        80->"#include <iostream>\nint main(){ int n=4,count=0; for(int i=0;i<n;++i)for(int j=0;j<n;++j)++count; std::cout<<count; }\n预期16。n=0时0，n=8时64；由执行次数解释O(n²)。"
        else->"请选择C++基础中的具体知识点，再运行其对应示例。"
    }
}
